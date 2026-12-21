package com.circleup.expense.service;

import com.circleup.expense.client.GroupMembershipClient;
import com.circleup.expense.domain.BalanceStatus;
import com.circleup.expense.domain.Expense;
import com.circleup.expense.domain.Settlement;
import com.circleup.expense.domain.SettlementStatus;
import com.circleup.expense.domain.SplitType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class SettlementServiceTest {

	@Autowired
	private ExpenseService expenseService;

	@Autowired
	private BalanceService balanceService;

	@Autowired
	private SettlementService settlementService;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	@Test
	void recordsPartialAndFullSettlementsAndRecalculatesBalances() {
		UUID groupId = UUID.randomUUID();
		UUID creditor = UUID.randomUUID();
		UUID debtor = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(groupId, debtor)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, creditor)).thenReturn(true);

		expenseService.createFixedExpense(
				groupId,
				"Hotel",
				new BigDecimal("100.00"),
				creditor,
				LocalDate.of(2026, 12, 20),
				List.of(
						new FixedSplitShare(creditor, new BigDecimal("20.00")),
						new FixedSplitShare(debtor, new BigDecimal("80.00"))
				)
		);

		Settlement partial = settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("30.00"), "First installment", "key-1", debtor
		));
		assertThat(partial.getStatus()).isEqualTo(SettlementStatus.PARTIAL);
		assertThat(partial.getAmount()).isEqualByComparingTo("30.00");

		BalanceService.GroupBalanceSnapshot afterFirst = balanceService.getGroupBalances(groupId);
		assertThat(afterFirst.netBalanceSum()).isEqualByComparingTo("0.00");
		assertThat(afterFirst.findBalance(debtor).netBalance()).isEqualByComparingTo("-50.00");
		assertThat(afterFirst.findBalance(creditor).netBalance()).isEqualByComparingTo("50.00");

		Settlement secondPartial = settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("20.00"), "Second installment", "key-2", debtor
		));
		assertThat(secondPartial.getStatus()).isEqualTo(SettlementStatus.PARTIAL);

		Settlement finalSettlement = settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("30.00"), "Final payment", "key-3", debtor
		));
		assertThat(finalSettlement.getStatus()).isEqualTo(SettlementStatus.COMPLETED);

		BalanceService.GroupBalanceSnapshot settledSnapshot = balanceService.getGroupBalances(groupId);
		assertThat(settledSnapshot.totalSettledAmount()).isEqualByComparingTo("80.00");
		assertThat(settledSnapshot.netBalanceSum()).isEqualByComparingTo("0.00");
		assertThat(settledSnapshot.findBalance(debtor).status()).isEqualTo(BalanceStatus.SETTLED);
		assertThat(settledSnapshot.findBalance(creditor).status()).isEqualTo(BalanceStatus.SETTLED);
		assertThat(settledSnapshot.simplifiedDebts()).isEmpty();

		List<Settlement> history = settlementService.getSettlementsForGroup(groupId);
		assertThat(history).hasSize(3);
		assertThat(settlementService.getSettlementsForGroupParticipant(groupId, debtor)).hasSize(3);
	}

	@Test
	void rejectsOverpaymentZeroNegativeDuplicateAndInvalidParticipants() {
		UUID groupId = UUID.randomUUID();
		UUID creditor = UUID.randomUUID();
		UUID debtor = UUID.randomUUID();
		UUID outsider = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(groupId, debtor)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, creditor)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, outsider)).thenReturn(false);

		expenseService.createFixedExpense(
				groupId,
				"Trip fuel",
				new BigDecimal("50.00"),
				creditor,
				LocalDate.of(2026, 12, 20),
				List.of(
						new FixedSplitShare(creditor, new BigDecimal("10.00")),
						new FixedSplitShare(debtor, new BigDecimal("40.00"))
				)
		);

		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, BigDecimal.ZERO, null, null, debtor
		))).isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("-5.00"), null, null, debtor
		))).isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, debtor, new BigDecimal("10.00"), null, null, debtor
		))).isInstanceOf(IllegalArgumentException.class);

		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, outsider, creditor, new BigDecimal("10.00"), null, null, creditor
		))).isInstanceOf(IllegalArgumentException.class);

		// Missing actor rejected
		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("10.00"), null, null, null
		))).isInstanceOf(ExpenseAccessDeniedException.class);

		// Creditor cannot settle to debtor
		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, creditor, debtor, new BigDecimal("10.00"), null, null, creditor
		))).isInstanceOf(SettlementConflictException.class);

		// Overpayment rejected
		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("40.01"), null, null, debtor
		))).isInstanceOf(SettlementConflictException.class);

		// Unauthorized 3rd-party actor rejected
		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("20.00"), null, null, outsider
		))).isInstanceOf(ExpenseAccessDeniedException.class);

		// Duplicate idempotency key rejected
		settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("20.00"), "Part 1", "dup-key-1", debtor
		));
		assertThatThrownBy(() -> settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("20.00"), "Part 1 retry", "dup-key-1", debtor
		))).isInstanceOf(SettlementConflictException.class);
	}

	@Test
	void preservesHistoricalSettlementRecordsWhenExpensesChange() {
		UUID groupId = UUID.randomUUID();
		UUID creditor = UUID.randomUUID();
		UUID debtor = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(groupId, debtor)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, creditor)).thenReturn(true);

		Expense expense = expenseService.createEqualExpense(
				groupId,
				"Lunch",
				new BigDecimal("100.00"),
				creditor,
				LocalDate.of(2026, 12, 20),
				List.of(creditor, debtor)
		);

		Settlement settlement = settlementService.recordSettlement(new RecordSettlementCommand(
				groupId, debtor, creditor, new BigDecimal("50.00"), "Settled lunch", null, debtor
		));

		// Update expense total to 140.00 (each share 70.00) -> debtor owes 20.00 more; history stays intact
		expenseService.updateExpense(expense.getId(), new SaveExpenseCommand(
				groupId,
				"Lunch + dessert",
				new BigDecimal("140.00"),
				SplitType.EQUAL,
				creditor,
				LocalDate.of(2026, 12, 20),
				List.of(
						new SaveExpenseCommand.ParticipantInput(creditor, null, null),
						new SaveExpenseCommand.ParticipantInput(debtor, null, null)
				)
		));

		assertThat(settlementService.getSettlement(settlement.getId()).getAmount()).isEqualByComparingTo("50.00");
		assertThat(settlementService.getSettlementsForGroup(groupId)).hasSize(1);
		BalanceService.GroupBalanceSnapshot updated = balanceService.getGroupBalances(groupId);
		assertThat(updated.findBalance(debtor).netBalance()).isEqualByComparingTo("-20.00");
		assertThat(updated.findBalance(creditor).netBalance()).isEqualByComparingTo("20.00");
	}

	@Test
	void preventsConcurrentOverpaymentAcrossSimultaneousSettlementRequests() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID creditor = UUID.randomUUID();
		UUID debtor = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(groupId, debtor)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, creditor)).thenReturn(true);

		expenseService.createFixedExpense(
				groupId,
				"Concert tickets",
				new BigDecimal("100.00"),
				creditor,
				LocalDate.of(2026, 12, 20),
				List.of(
						new FixedSplitShare(creditor, new BigDecimal("0.00")),
						new FixedSplitShare(debtor, new BigDecimal("100.00"))
				)
		);

		int threadCount = 8;
		ExecutorService executor = Executors.newFixedThreadPool(threadCount);
		CountDownLatch ready = new CountDownLatch(threadCount);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Boolean>> futures = new ArrayList<>();
		List<Throwable> conflicts = Collections.synchronizedList(new ArrayList<>());

		try {
			for (int i = 0; i < threadCount; i++) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					start.await(5, TimeUnit.SECONDS);
					try {
						settlementService.recordSettlement(new RecordSettlementCommand(
								groupId, debtor, creditor, new BigDecimal("100.00"), "Concurrent settle", null, debtor
						));
						return true;
					} catch (SettlementConflictException ex) {
						conflicts.add(ex);
						return false;
					}
				}));
			}

			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			int succeeded = 0;
			for (Future<Boolean> future : futures) {
				if (Boolean.TRUE.equals(future.get(15, TimeUnit.SECONDS))) {
					succeeded++;
				}
			}

			assertThat(succeeded).isEqualTo(1);
			assertThat(conflicts).hasSize(threadCount - 1);

			BalanceService.GroupBalanceSnapshot snapshot = balanceService.getGroupBalances(groupId);
			assertThat(snapshot.totalSettledAmount()).isEqualByComparingTo("100.00");
			assertThat(snapshot.findBalance(debtor).netBalance()).isEqualByComparingTo("0.00");
			assertThat(snapshot.findBalance(creditor).netBalance()).isEqualByComparingTo("0.00");
			assertThat(settlementService.getSettlementsForGroup(groupId)).hasSize(1);
		} finally {
			executor.shutdownNow();
		}
	}
}
