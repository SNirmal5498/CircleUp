package com.circleup.expense.service;

import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomSplitCalculatorTest {

	private final CustomSplitCalculator calculator = new CustomSplitCalculator();

	@Test
	void calculatesCustomSharesMatchingTotalAndMarksPayerPaidAmount() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();
		UUID member3 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("150.00"),
				payer,
				List.of(
						new CustomSplitShare(payer, new BigDecimal("80.25")),
						new CustomSplitShare(member2, new BigDecimal("49.75")),
						new CustomSplitShare(member3, new BigDecimal("20.00"))
				)
		);

		assertThat(splits).hasSize(3);
		assertThat(splits.get(0).getShareAmount()).isEqualTo("80.25");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("150.00");
		assertThat(splits.get(0).getSharePercentage()).isNull();

		assertThat(splits.get(1).getShareAmount()).isEqualTo("49.75");
		assertThat(splits.get(1).getPaidAmount()).isEqualTo("0.00");

		assertThat(splits.get(2).getShareAmount()).isEqualTo("20.00");
		assertThat(splits.get(2).getPaidAmount()).isEqualTo("0.00");

		BigDecimal sum = MoneyPolicy.sum(splits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(sum).isEqualByComparingTo("150.00");
	}

	@Test
	void allowsZeroShareForParticipantWhenOtherParticipantsCoverTotal() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("45.50"),
				payer,
				List.of(
						new CustomSplitShare(payer, BigDecimal.ZERO),
						new CustomSplitShare(member2, new BigDecimal("45.50"))
				)
		);

		assertThat(splits.get(0).getShareAmount()).isEqualTo("0.00");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("45.50");
		assertThat(splits.get(1).getShareAmount()).isEqualTo("45.50");
		assertThat(splits.get(1).getPaidAmount()).isEqualTo("0.00");
	}

	@Test
	void rejectsCustomShareSumMismatch() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(
						new CustomSplitShare(payer, new BigDecimal("50.00")),
						new CustomSplitShare(member2, new BigDecimal("40.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("must equal total amount");
	}

	@Test
	void rejectsNegativeAmountsNullsAndDuplicateParticipants() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				List.of(
						new CustomSplitShare(payer, new BigDecimal("-5.00")),
						new CustomSplitShare(member2, new BigDecimal("55.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("negative");

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				List.of(
						new CustomSplitShare(payer, new BigDecimal("25.00")),
						new CustomSplitShare(payer, new BigDecimal("25.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Duplicate");

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				Arrays.asList(new CustomSplitShare(payer, new BigDecimal("50.00")), null)
		))
				.isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				List.of(new CustomSplitShare(payer, null))
		))
				.isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				List.of()
		))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
