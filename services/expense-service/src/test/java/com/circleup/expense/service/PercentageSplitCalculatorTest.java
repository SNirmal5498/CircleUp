package com.circleup.expense.service;

import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PercentageSplitCalculatorTest {

	private final PercentageSplitCalculator calculator = new PercentageSplitCalculator();

	@Test
	void splitsByExactPercentagesAndStoresSharePercentages() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();
		UUID member3 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("200.00"),
				payer,
				List.of(
						new PercentageSplitShare(payer, new BigDecimal("50.00")),
						new PercentageSplitShare(member2, new BigDecimal("30.00")),
						new PercentageSplitShare(member3, new BigDecimal("20.00"))
				)
		);

		assertThat(splits).hasSize(3);
		assertThat(splits.get(0).getShareAmount()).isEqualTo("100.00");
		assertThat(splits.get(0).getPaidAmount()).isEqualTo("200.00");
		assertThat(splits.get(0).getSharePercentage()).isEqualTo("50.00");

		assertThat(splits.get(1).getShareAmount()).isEqualTo("60.00");
		assertThat(splits.get(1).getPaidAmount()).isEqualTo("0.00");
		assertThat(splits.get(1).getSharePercentage()).isEqualTo("30.00");

		assertThat(splits.get(2).getShareAmount()).isEqualTo("40.00");
		assertThat(splits.get(2).getPaidAmount()).isEqualTo("0.00");
		assertThat(splits.get(2).getSharePercentage()).isEqualTo("20.00");

		BigDecimal totalShares = MoneyPolicy.sum(splits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(totalShares).isEqualByComparingTo("200.00");
	}

	@Test
	void adjustsPositiveRoundingRemainderSoSharesMatchTotalExactly() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();
		UUID member3 = UUID.randomUUID();

		// 10.00 * 33.33% = 3.33, 10.00 * 33.34% = 3.33 -> sum 9.99 -> +0.01 remainder
		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("10.00"),
				payer,
				List.of(
						new PercentageSplitShare(payer, new BigDecimal("33.33")),
						new PercentageSplitShare(member2, new BigDecimal("33.33")),
						new PercentageSplitShare(member3, new BigDecimal("33.34"))
				)
		);

		assertThat(splits.get(0).getShareAmount()).isEqualTo("3.34");
		assertThat(splits.get(1).getShareAmount()).isEqualTo("3.33");
		assertThat(splits.get(2).getShareAmount()).isEqualTo("3.33");
		BigDecimal totalShares = MoneyPolicy.sum(splits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(totalShares).isEqualByComparingTo("10.00");
	}

	@Test
	void adjustsNegativeRoundingExcessWhenHalfUpRoundsMultipleSharesUp() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		// 10.01 * 50.00% = 5.005 -> HALF_UP = 5.01 for both -> 10.02 -> -0.01 adjustment
		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("10.01"),
				payer,
				List.of(
						new PercentageSplitShare(payer, new BigDecimal("50.00")),
						new PercentageSplitShare(member2, new BigDecimal("50.00"))
				)
		);

		assertThat(splits.get(0).getShareAmount()).isEqualTo("5.00");
		assertThat(splits.get(1).getShareAmount()).isEqualTo("5.01");
		BigDecimal totalShares = MoneyPolicy.sum(splits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(totalShares).isEqualByComparingTo("10.01");
	}

	@Test
	void doesNotGiveRoundingRemainderToZeroPercentageMember() {
		UUID zeroMember = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();
		UUID member3 = UUID.randomUUID();

		List<ExpenseSplit> splits = calculator.calculate(
				new BigDecimal("10.00"),
				member2,
				List.of(
						new PercentageSplitShare(zeroMember, BigDecimal.ZERO),
						new PercentageSplitShare(member2, new BigDecimal("33.33")),
						new PercentageSplitShare(member3, new BigDecimal("66.67"))
				)
		);

		assertThat(splits.get(0).getShareAmount()).isEqualTo("0.00");
		BigDecimal totalShares = MoneyPolicy.sum(splits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(totalShares).isEqualByComparingTo("10.00");
	}

	@Test
	void rejectsInvalidPercentagesAndNonHundredTotal() {
		UUID payer = UUID.randomUUID();
		UUID member2 = UUID.randomUUID();

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(
						new PercentageSplitShare(payer, new BigDecimal("60.00")),
						new PercentageSplitShare(member2, new BigDecimal("30.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("100.00");

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(
						new PercentageSplitShare(payer, new BigDecimal("-5.00")),
						new PercentageSplitShare(member2, new BigDecimal("105.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("between 0.00 and 100.00");

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(
						new PercentageSplitShare(payer, new BigDecimal("50.00")),
						new PercentageSplitShare(payer, new BigDecimal("50.00"))
				)
		))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Duplicate");

		assertThatThrownBy(() -> calculator.calculate(
				new BigDecimal("100.00"),
				payer,
				List.of(new PercentageSplitShare(payer, null))
		))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
