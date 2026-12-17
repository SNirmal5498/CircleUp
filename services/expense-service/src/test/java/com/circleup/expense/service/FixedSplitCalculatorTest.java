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

class FixedSplitCalculatorTest {

	private final FixedSplitCalculator calculator = new FixedSplitCalculator();

	@Test
	void splitsFixedAmountsMatchingTotalAndMarksPayerPaidAmount() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();
		UUID member3 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(
						new FixedSplitShare(payer, new BigDecimal("50.00")),
						new FixedSplitShare(member2, new BigDecimal("35.50")),
						new FixedSplitShare(member3, new BigDecimal("14.50"))
				)
		);

		assertThat(splits).hasSize(3);
		assertThat(splits.get(0).getShareAmount()).isEqualTo("50.00");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("100.00");
		assertThat(splits.get(0).getSharePercentage()).isNull();

		assertThat(splits.get(1).getShareAmount()).isEqualTo("35.50");
		assertThat(splits.get(1).getPaidAmount()).isEqualTo("0.00");

		assertThat(splits.get(2).getShareAmount()).isEqualTo("14.50");
		assertThat(splits.get(2).getPaidAmount()).isEqualTo("0.00");

		BigDecimal sum = MoneyPolicy.sum(splits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(sum).isEqualByComparingTo("100.00");
	}

	@Test
	void allowsZeroShareForNonParticipatingOrExemptMemberWhenOthersCoverTotal() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("60.00"),
				payer,
				List.of(
						new FixedSplitShare(payer, BigDecimal.ZERO),
						new FixedSplitShare(member2, new BigDecimal("60.00"))
				)
		);

		assertThat(splits.get(0).getShareAmount()).isEqualTo("0.00");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("60.00");
		assertThat(splits.get(1).getShareAmount()).isEqualTo("60.00");
		assertThat(splits.get(1).getPaidAmount()).isEqualTo("0.00");
	}

	@Test
	void rejectsAmountMismatch() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(
						new FixedSplitShare(payer, new BigDecimal("60.00")),
						new FixedSplitShare(member2, new BigDecimal("39.99"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("must equal total amount");
	}

	@Test
	void rejectsNegativeAmountsNullsAndDuplicateUsers() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				List.of(
						new FixedSplitShare(payer, new BigDecimal("-10.00")),
						new FixedSplitShare(member2, new BigDecimal("60.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("negative");

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				List.of(
						new FixedSplitShare(payer, new BigDecimal("25.00")),
						new FixedSplitShare(payer, new BigDecimal("25.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Duplicate");

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				Arrays.asList(new FixedSplitShare(payer, new BigDecimal("50.00")), null)
		))
				.isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("50.00"),
				payer,
				List.of(new FixedSplitShare(payer, null))
		))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
