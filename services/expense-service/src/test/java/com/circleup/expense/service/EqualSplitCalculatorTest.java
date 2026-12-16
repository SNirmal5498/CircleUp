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

class EqualSplitCalculatorTest {

	private final EqualSplitCalculator calculator = new EqualSplitCalculator();

	@Test
	void splitsEquallyAmongThreeMembersAndMarksPayerPaidAmount() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();
		UUID member3 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(payer, member2, member3)
		);

		assertThat(splits).hasSize(3);
		assertThat(splits.get(0).getUserId()).isEqualTo(payer);
		assertThat(splits.get(0).getShareAmount()).isEqualTo("33.34");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("100.00");

		assertThat(splits.get(1).getUserId()).isEqualTo(member2);
		assertThat(splits.get(1).getShareAmount()).isEqualTo("33.33");
		assertThat(splits.get(1).getPaidAmount()).isEqualTo("0.00");

		assertThat(splits.get(2).getUserId()).isEqualTo(member3);
		assertThat(splits.get(2).getShareAmount()).isEqualTo("33.33");
		assertThat(splits.get(2).getPaidAmount()).isEqualTo("0.00");

		BigDecimal totalShares = MoneyPolicy.sum(splits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(totalShares).isEqualByComparingTo("100.00");
	}

	@Test
	void supportsPayerWhoIsNotAmongSplitParticipants() {
		UUID payer = UUID.randomUUID();
		UUID member1 = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("75.00"),
				payer,
				List.of(member1, member2)
		);

		assertThat(splits).hasSize(2);
		assertThat(splits.get(0).getShareAmount()).isEqualTo("37.50");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("0.00");
		assertThat(splits.get(1).getShareAmount()).isEqualTo("37.50");
		assertThat(splits.get(1).getPaidAmount()).isEqualTo("0.00");
	}

	@Test
	void supportsSingleParticipantExpense() {
		UUID payer = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("49.9"),
				payer,
				List.of(payer)
		);

		assertThat(splits).hasSize(1);
		assertThat(splits.get(0).getShareAmount()).isEqualTo("49.90");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("49.90");
	}

	@Test
	void rejectsDuplicateParticipantsAndInvalidInputs() {
		UUID payer = UUID.randomUUID();
		UUID member = UUID.randomUUID();

		assertThatThrownBy(() -> calculator.calculate(new BigDecimal("50.00"), payer, List.of(payer, payer)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Duplicate");

		assertThatThrownBy(() -> calculator.calculate(new BigDecimal("50.00"), payer, List.of()))
				.isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> calculator.calculate(new BigDecimal("50.00"), payer, Arrays.asList(payer, null)))
				.isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> calculator.calculate(BigDecimal.ZERO, payer, List.of(payer, member)))
				.isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> calculator.calculate(new BigDecimal("50.00"), null, List.of(payer, member)))
				.isInstanceOf(NullPointerException.class);
	}
}
