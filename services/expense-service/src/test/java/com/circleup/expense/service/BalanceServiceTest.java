package com.circleup.expense.service;

import com.circleup.expense.domain.BalanceStatus;
import com.circleup.expense.domain.MoneyPolicy;
import com.circleup.expense.domain.SplitType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BalanceServiceTest {

	@Autowired
	private ExpenseService expenseService;

	@Autowired
	private BalanceService balanceService;

	@Test
	void calculatesGroupBalancesForSingleExpenseWithMultipleParticipants() {
		UUID groupId = UUID.randomUUID();
		UUID alice = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID bob = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID carol = UUID.fromString("00000000-0000-0000-0000-000000000003");

		expenseService.createEqualExpense(
				groupId,
				"Dinner",
				new BigDecimal("100.00"),
				alice,
				LocalDate.of(2026, 12, 20),
				List.of(alice, bob, carol)
		);

		BalanceService.GroupBalanceSnapshot snapshot = balanceService.getGroupBalances(groupId);
		assertThat(snapshot.totalExpenseAmount()).isEqualByComparingTo("100.00");
		assertThat(snapshot.netBalanceSum()).isEqualByComparingTo("0.00");
		assertThat(snapshot.balances()).hasSize(3);

		BalanceService.ParticipantBalance aliceBal = snapshot.findBalance(alice);
		BalanceService.ParticipantBalance bobBal = snapshot.findBalance(bob);
		BalanceService.ParticipantBalance carolBal = snapshot.findBalance(carol);

		assertThat(aliceBal.netBalance()).isEqualByComparingTo("66.66");
		assertThat(aliceBal.status()).isEqualTo(BalanceStatus.CREDITOR);
		assertThat(bobBal.netBalance()).isEqualByComparingTo("-33.33");
		assertThat(bobBal.status()).isEqualTo(BalanceStatus.DEBTOR);
		assertThat(carolBal.netBalance()).isEqualByComparingTo("-33.33");
		assertThat(carolBal.status()).isEqualTo(BalanceStatus.DEBTOR);

		assertThat(snapshot.simplifiedDebts()).containsExactlyInAnyOrder(
				new DebtSimplifier.SimplifiedDebt(bob, alice, new BigDecimal("33.33")),
				new DebtSimplifier.SimplifiedDebt(carol, alice, new BigDecimal("33.33"))
		);
	}

	@Test
	void aggregatesMultipleExpensesForSameParticipantsAndHandlesExternalPayer() {
		UUID groupId = UUID.randomUUID();
		UUID alice = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID bob = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID carol = UUID.fromString("00000000-0000-0000-0000-000000000003");

		// Expense 1: Alice pays 90.00 equally for Alice, Bob, Carol (each 30.00) -> Alice +60, Bob -30, Carol -30
		expenseService.createEqualExpense(
				groupId,
				"Groceries",
				new BigDecimal("90.00"),
				alice,
				LocalDate.of(2026, 12, 18),
				List.of(alice, bob, carol)
		);

		// Expense 2: Bob pays 60.00 for Alice & Carol (30.00 each, Bob not in splits) -> Alice -30, Bob +60, Carol -30
		expenseService.createEqualExpense(
				groupId,
				"Tickets",
				new BigDecimal("60.00"),
				bob,
				LocalDate.of(2026, 12, 19),
				List.of(alice, carol)
		);

		// Net: Alice = +30.00, Bob = +30.00, Carol = -60.00 -> sum = 0.00
		BalanceService.GroupBalanceSnapshot snapshot = balanceService.getGroupBalances(groupId);
		assertThat(snapshot.totalExpenseAmount()).isEqualByComparingTo("150.00");
		assertThat(snapshot.netBalanceSum()).isEqualByComparingTo("0.00");
		assertThat(MoneyPolicy.sum(snapshot.balances().stream().map(BalanceService.ParticipantBalance::netBalance).toList()))
				.isEqualByComparingTo("0.00");

		assertThat(snapshot.findBalance(alice).netBalance()).isEqualByComparingTo("30.00");
		assertThat(snapshot.findBalance(bob).netBalance()).isEqualByComparingTo("30.00");
		assertThat(snapshot.findBalance(carol).netBalance()).isEqualByComparingTo("-60.00");

		BalanceService.ParticipantBalanceDetail carolDetail = balanceService.getParticipantBalance(groupId, carol);
		assertThat(carolDetail.balance().status()).isEqualTo(BalanceStatus.DEBTOR);
		assertThat(carolDetail.owes()).hasSize(2);
		assertThat(carolDetail.owedBy()).isEmpty();
	}

	@Test
	void returnsSettledBalanceForSelfPaidSingleParticipantExpense() {
		UUID groupId = UUID.randomUUID();
		UUID alice = UUID.randomUUID();

		expenseService.createExpense(new SaveExpenseCommand(
				groupId,
				"Solo meal",
				new BigDecimal("25.00"),
				SplitType.EQUAL,
				alice,
				LocalDate.of(2026, 12, 20),
				List.of(new SaveExpenseCommand.ParticipantInput(alice, null, null))
		));

		BalanceService.GroupBalanceSnapshot snapshot = balanceService.getGroupBalances(groupId);
		assertThat(snapshot.netBalanceSum()).isEqualByComparingTo("0.00");
		assertThat(snapshot.findBalance(alice).netBalance()).isEqualByComparingTo("0.00");
		assertThat(snapshot.findBalance(alice).status()).isEqualTo(BalanceStatus.SETTLED);
		assertThat(snapshot.simplifiedDebts()).isEmpty();
	}
}
