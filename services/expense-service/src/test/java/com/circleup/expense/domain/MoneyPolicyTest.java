package com.circleup.expense.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyPolicyTest {

	@Test
	void roundUsesHalfUpToTwoDecimalPlaces() {
		assertThat(MoneyPolicy.round(new BigDecimal("10.125"))).isEqualByComparingTo("10.13");
		assertThat(MoneyPolicy.round(new BigDecimal("10.124"))).isEqualByComparingTo("10.12");
		assertThat(MoneyPolicy.round(new BigDecimal("100"))).isEqualTo("100.00");
		assertThat(MoneyPolicy.round(new BigDecimal("100")).scale()).isEqualTo(2);
	}

	@Test
	void splitEquallySplitsHundredAmongThreeWithoutLosingMoney() {
		BigDecimal total = new BigDecimal("100.00");

		List<BigDecimal> shares = MoneyPolicy.splitEqually(total, 3);

		assertThat(shares).containsExactly(
				new BigDecimal("33.34"),
				new BigDecimal("33.33"),
				new BigDecimal("33.33")
		);
		assertThat(MoneyPolicy.sum(shares)).isEqualByComparingTo(total);
	}

	@Test
	void splitEquallyHandlesExactDivision() {
		BigDecimal total = new BigDecimal("90.00");

		List<BigDecimal> shares = MoneyPolicy.splitEqually(total, 3);

		assertThat(shares).containsExactly(
				new BigDecimal("30.00"),
				new BigDecimal("30.00"),
				new BigDecimal("30.00")
		);
		assertThat(MoneyPolicy.sum(shares)).isEqualByComparingTo(total);
	}

	@Test
	void splitEquallyDistributesMultipleRemainderCentsDeterministically() {
		BigDecimal total = new BigDecimal("100.00");

		List<BigDecimal> shares = MoneyPolicy.splitEqually(total, 6);

		assertThat(shares).containsExactly(
				new BigDecimal("16.67"),
				new BigDecimal("16.67"),
				new BigDecimal("16.67"),
				new BigDecimal("16.67"),
				new BigDecimal("16.66"),
				new BigDecimal("16.66")
		);
		assertThat(MoneyPolicy.sum(shares)).isEqualByComparingTo(total);
	}

	@Test
	void splitEquallyHandlesTinyAmountSmallerThanParticipantCount() {
		BigDecimal total = new BigDecimal("0.01");

		List<BigDecimal> shares = MoneyPolicy.splitEqually(total, 3);

		assertThat(shares).containsExactly(
				new BigDecimal("0.01"),
				new BigDecimal("0.00"),
				new BigDecimal("0.00")
		);
		assertThat(MoneyPolicy.sum(shares)).isEqualByComparingTo(total);
	}

	@Test
	void splitEquallyRejectsInvalidInputs() {
		assertThatThrownBy(() -> MoneyPolicy.splitEqually(null, 2))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> MoneyPolicy.splitEqually(BigDecimal.ZERO, 2))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> MoneyPolicy.splitEqually(new BigDecimal("-10.00"), 2))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> MoneyPolicy.splitEqually(new BigDecimal("10.00"), 0))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
