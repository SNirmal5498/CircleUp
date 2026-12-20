package com.circleup.expense.service;

import com.circleup.expense.domain.MoneyPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DebtSimplifierTest {

	private final DebtSimplifier simplifier = new DebtSimplifier();

	@Test
	void simplifiesOneDebtorAndOneCreditor() {
		UUID debtor = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID creditor = UUID.fromString("00000000-0000-0000-0000-000000000002");

		List<DebtSimplifier.SimplifiedDebt> debts = simplifier.simplify(Map.of(
				debtor, new BigDecimal("-45.75"),
				creditor, new BigDecimal("45.75")
		));

		assertThat(debts).containsExactly(
				new DebtSimplifier.SimplifiedDebt(debtor, creditor, new BigDecimal("45.75"))
		);
	}

	@Test
	void simplifiesMultipleDebtorsAndCreditorsWithMinimalExactMatchesAndZeroLoss() {
		UUID d1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID d2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID c1 = UUID.fromString("00000000-0000-0000-0000-000000000003");
		UUID c2 = UUID.fromString("00000000-0000-0000-0000-000000000004");
		UUID c3 = UUID.fromString("00000000-0000-0000-0000-000000000005");

		// Exact pair: d2 (30.00) -> c2 (30.00); remainder: d1 (70.00) -> c1 (50.00) & c3 (20.00) = 3 transfers
		List<DebtSimplifier.SimplifiedDebt> debts = simplifier.simplify(Map.of(
				d1, new BigDecimal("-70.00"),
				d2, new BigDecimal("-30.00"),
				c1, new BigDecimal("50.00"),
				c2, new BigDecimal("30.00"),
				c3, new BigDecimal("20.00")
		));

		assertThat(debts).hasSize(3);
		BigDecimal totalTransferred = MoneyPolicy.sum(
				debts.stream().map(DebtSimplifier.SimplifiedDebt::amount).toList()
		);
		assertThat(totalTransferred).isEqualByComparingTo("100.00");
		assertThat(debts).containsExactly(
				new DebtSimplifier.SimplifiedDebt(d1, c1, new BigDecimal("50.00")),
				new DebtSimplifier.SimplifiedDebt(d2, c2, new BigDecimal("30.00")),
				new DebtSimplifier.SimplifiedDebt(d1, c3, new BigDecimal("20.00"))
		);
	}

	@Test
	void handlesZeroBalancesAndEliminatesMiddlemanInChain() {
		UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID b = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID c = UUID.fromString("00000000-0000-0000-0000-000000000003");
		UUID settled = UUID.fromString("00000000-0000-0000-0000-000000000004");

		List<DebtSimplifier.SimplifiedDebt> allZero = simplifier.simplify(Map.of(
				a, BigDecimal.ZERO,
				b, new BigDecimal("0.00")
		));
		assertThat(allZero).isEmpty();

		List<DebtSimplifier.SimplifiedDebt> chain = simplifier.simplify(Map.of(
				a, new BigDecimal("100.00"),
				b, new BigDecimal("0.00"),
				c, new BigDecimal("-100.00"),
				settled, new BigDecimal("0.00")
		));
		assertThat(chain).containsExactly(
				new DebtSimplifier.SimplifiedDebt(c, a, new BigDecimal("100.00"))
		);
	}

	@Test
	void handlesExactDecimalCentsAndIsDeterministicAcrossInputOrders() {
		UUID u1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID u2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID u3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
		UUID u4 = UUID.fromString("00000000-0000-0000-0000-000000000004");

		Map<UUID, BigDecimal> order1 = new LinkedHashMap<>();
		order1.put(u1, new BigDecimal("66.66"));
		order1.put(u2, new BigDecimal("-33.33"));
		order1.put(u3, new BigDecimal("-33.34"));
		order1.put(u4, new BigDecimal("0.01"));

		Map<UUID, BigDecimal> order2 = new LinkedHashMap<>();
		order2.put(u4, new BigDecimal("0.01"));
		order2.put(u3, new BigDecimal("-33.34"));
		order2.put(u1, new BigDecimal("66.66"));
		order2.put(u2, new BigDecimal("-33.33"));

		List<DebtSimplifier.SimplifiedDebt> first = simplifier.simplify(order1);
		List<DebtSimplifier.SimplifiedDebt> second = simplifier.simplify(order2);

		assertThat(first).isEqualTo(second);
		BigDecimal sum = MoneyPolicy.sum(first.stream().map(DebtSimplifier.SimplifiedDebt::amount).toList());
		assertThat(sum).isEqualByComparingTo("66.67");
	}

	@Test
	void rejectsImbalancedGroupNetBalances() {
		UUID u1 = UUID.randomUUID();
		UUID u2 = UUID.randomUUID();

		assertThatThrownBy(() -> simplifier.simplify(Map.of(
				u1, new BigDecimal("50.00"),
				u2, new BigDecimal("-49.99")
		)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("0.00");
	}
}
