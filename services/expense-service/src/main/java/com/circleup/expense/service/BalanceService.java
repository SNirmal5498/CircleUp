package com.circleup.expense.service;

import com.circleup.expense.domain.BalanceStatus;
import com.circleup.expense.domain.Expense;
import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;
import com.circleup.expense.domain.Settlement;
import com.circleup.expense.repository.ExpenseRepository;
import com.circleup.expense.repository.SettlementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Calculates group-level and per-participant expense balances and simplified debts
 * using exact {@link BigDecimal} arithmetic.
 */
@Service
@Transactional(readOnly = true)
public class BalanceService {

	private final ExpenseRepository expenseRepository;
	private final SettlementRepository settlementRepository;
	private final DebtSimplifier debtSimplifier;

	public BalanceService(
			ExpenseRepository expenseRepository,
			SettlementRepository settlementRepository,
			DebtSimplifier debtSimplifier) {
		this.expenseRepository = expenseRepository;
		this.settlementRepository = settlementRepository;
		this.debtSimplifier = debtSimplifier;
	}

	/**
	 * Computes a consistent balance and simplified-debt snapshot for {@code groupId}.
	 */
	public GroupBalanceSnapshot getGroupBalances(UUID groupId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");

		List<Expense> expenses = expenseRepository.findByGroupIdOrderByExpenseDateDescCreatedAtDesc(groupId);
		List<Settlement> settlements = settlementRepository.findByGroupIdOrderBySettledAtDescCreatedAtDesc(groupId);

		Map<UUID, BigDecimal> totalPaidByUser = new HashMap<>();
		Map<UUID, BigDecimal> totalShareByUser = new HashMap<>();
		Map<UUID, BigDecimal> settlementsPaidByUser = new HashMap<>();
		Map<UUID, BigDecimal> settlementsReceivedByUser = new HashMap<>();
		Set<UUID> expenseParticipants = new HashSet<>();
		Set<UUID> allUsers = new TreeSet<>(Comparator.comparing(UUID::toString));

		BigDecimal totalExpenseAmount = MoneyPolicy.ZERO;
		for (Expense expense : expenses) {
			BigDecimal expenseTotal = MoneyPolicy.round(expense.getTotalAmount());
			totalExpenseAmount = totalExpenseAmount.add(expenseTotal);

			UUID payerId = expense.getPaidByUserId();
			totalPaidByUser.merge(payerId, expenseTotal, BigDecimal::add);
			expenseParticipants.add(payerId);
			allUsers.add(payerId);

			for (ExpenseSplit split : expense.getSplits()) {
				UUID userId = split.getUserId();
				BigDecimal share = MoneyPolicy.round(split.getShareAmount());
				totalShareByUser.merge(userId, share, BigDecimal::add);
				expenseParticipants.add(userId);
				allUsers.add(userId);
			}
		}

		BigDecimal totalSettledAmount = MoneyPolicy.ZERO;
		for (Settlement settlement : settlements) {
			BigDecimal amount = MoneyPolicy.round(settlement.getAmount());
			totalSettledAmount = totalSettledAmount.add(amount);

			settlementsPaidByUser.merge(settlement.getFromUserId(), amount, BigDecimal::add);
			settlementsReceivedByUser.merge(settlement.getToUserId(), amount, BigDecimal::add);
			allUsers.add(settlement.getFromUserId());
			allUsers.add(settlement.getToUserId());
		}

		Map<UUID, BigDecimal> netBalanceMap = new LinkedHashMap<>();
		List<ParticipantBalance> participantBalances = new ArrayList<>(allUsers.size());
		BigDecimal netBalanceSum = MoneyPolicy.ZERO;

		for (UUID userId : allUsers) {
			BigDecimal paid = MoneyPolicy.round(totalPaidByUser.getOrDefault(userId, MoneyPolicy.ZERO));
			BigDecimal share = MoneyPolicy.round(totalShareByUser.getOrDefault(userId, MoneyPolicy.ZERO));
			BigDecimal settledPaid = MoneyPolicy.round(settlementsPaidByUser.getOrDefault(userId, MoneyPolicy.ZERO));
			BigDecimal settledReceived = MoneyPolicy.round(settlementsReceivedByUser.getOrDefault(userId, MoneyPolicy.ZERO));

			BigDecimal netBalance = MoneyPolicy.round(
					paid.subtract(share).add(settledPaid).subtract(settledReceived)
			);
			BalanceStatus status = resolveBalanceStatus(netBalance);

			netBalanceMap.put(userId, netBalance);
			netBalanceSum = netBalanceSum.add(netBalance);
			participantBalances.add(new ParticipantBalance(
					userId,
					paid,
					share,
					settledPaid,
					settledReceived,
					netBalance,
					status
			));
		}

		netBalanceSum = MoneyPolicy.round(netBalanceSum);
		if (netBalanceSum.compareTo(MoneyPolicy.ZERO) != 0) {
			throw new IllegalStateException("Group net balance invariant violated: sum=" + netBalanceSum);
		}

		List<DebtSimplifier.SimplifiedDebt> simplifiedDebts = debtSimplifier.simplify(netBalanceMap);

		return new GroupBalanceSnapshot(
				groupId,
				MoneyPolicy.round(totalExpenseAmount),
				MoneyPolicy.round(totalSettledAmount),
				netBalanceSum,
				Collections.unmodifiableList(participantBalances),
				Collections.unmodifiableSet(expenseParticipants),
				simplifiedDebts
		);
	}

	/**
	 * Computes the balance summary and directional obligations for a single participant in {@code groupId}.
	 */
	public ParticipantBalanceDetail getParticipantBalance(UUID groupId, UUID userId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		Objects.requireNonNull(userId, "User ID must not be null");

		GroupBalanceSnapshot snapshot = getGroupBalances(groupId);
		ParticipantBalance balance = snapshot.balances().stream()
				.filter(entry -> entry.userId().equals(userId))
				.findFirst()
				.orElse(new ParticipantBalance(
						userId,
						MoneyPolicy.ZERO,
						MoneyPolicy.ZERO,
						MoneyPolicy.ZERO,
						MoneyPolicy.ZERO,
						MoneyPolicy.ZERO,
						BalanceStatus.SETTLED
				));

		List<DebtSimplifier.SimplifiedDebt> owes = snapshot.simplifiedDebts().stream()
				.filter(debt -> debt.fromUserId().equals(userId))
				.toList();
		List<DebtSimplifier.SimplifiedDebt> owedBy = snapshot.simplifiedDebts().stream()
				.filter(debt -> debt.toUserId().equals(userId))
				.toList();

		return new ParticipantBalanceDetail(groupId, balance, owes, owedBy);
	}

	private BalanceStatus resolveBalanceStatus(BigDecimal netBalance) {
		int cmp = netBalance.compareTo(MoneyPolicy.ZERO);
		if (cmp > 0) {
			return BalanceStatus.CREDITOR;
		}
		if (cmp < 0) {
			return BalanceStatus.DEBTOR;
		}
		return BalanceStatus.SETTLED;
	}

	public record ParticipantBalance(
			UUID userId,
			BigDecimal totalPaid,
			BigDecimal totalShare,
			BigDecimal totalSettlementsPaid,
			BigDecimal totalSettlementsReceived,
			BigDecimal netBalance,
			BalanceStatus status) {
	}

	public record GroupBalanceSnapshot(
			UUID groupId,
			BigDecimal totalExpenseAmount,
			BigDecimal totalSettledAmount,
			BigDecimal netBalanceSum,
			List<ParticipantBalance> balances,
			Set<UUID> expenseParticipants,
			List<DebtSimplifier.SimplifiedDebt> simplifiedDebts) {

		public ParticipantBalance findBalance(UUID userId) {
			return balances.stream()
					.filter(b -> b.userId().equals(userId))
					.findFirst()
					.orElse(null);
		}
	}

	public record ParticipantBalanceDetail(
			UUID groupId,
			ParticipantBalance balance,
			List<DebtSimplifier.SimplifiedDebt> owes,
			List<DebtSimplifier.SimplifiedDebt> owedBy) {
	}
}
