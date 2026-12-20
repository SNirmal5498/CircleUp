package com.circleup.expense.service;

import com.circleup.expense.domain.MoneyPolicy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.UUID;

/**
 * Computes a deterministic, minimal set of settlement transfers from net group balances
 * without creating or losing any monetary value.
 */
@Component
public class DebtSimplifier {

	private static final Comparator<BalanceNode> LARGEST_FIRST =
			Comparator.comparing(BalanceNode::amount, Comparator.reverseOrder())
					.thenComparing(node -> node.userId().toString());

	private static final Comparator<SimplifiedDebt> TRANSFER_ORDER =
			Comparator.comparing(SimplifiedDebt::amount, Comparator.reverseOrder())
					.thenComparing(debt -> debt.fromUserId().toString())
					.thenComparing(debt -> debt.toUserId().toString());

	/**
	 * Simplifies participant net balances ({@code > 0} creditor, {@code < 0} debtor)
	 * into exact 2-decimal transfers whose total equals the total debtor and creditor amounts.
	 */
	public List<SimplifiedDebt> simplify(Map<UUID, BigDecimal> netBalances) {
		Objects.requireNonNull(netBalances, "Net balances map must not be null");

		BigDecimal netSum = MoneyPolicy.ZERO;
		List<BalanceNode> debtors = new ArrayList<>();
		List<BalanceNode> creditors = new ArrayList<>();

		for (Map.Entry<UUID, BigDecimal> entry : netBalances.entrySet()) {
			UUID userId = Objects.requireNonNull(entry.getKey(), "Participant user ID must not be null");
			BigDecimal rawBalance = Objects.requireNonNull(entry.getValue(), "Participant balance must not be null");
			BigDecimal normalized = MoneyPolicy.round(rawBalance);
			netSum = netSum.add(normalized);

			int cmp = normalized.compareTo(MoneyPolicy.ZERO);
			if (cmp < 0) {
				debtors.add(new BalanceNode(userId, normalized.abs()));
			} else if (cmp > 0) {
				creditors.add(new BalanceNode(userId, normalized));
			}
		}

		if (netSum.compareTo(MoneyPolicy.ZERO) != 0) {
			throw new IllegalStateException("Group net balances must sum to 0.00 but summed to " + netSum);
		}

		if (debtors.isEmpty() && creditors.isEmpty()) {
			return List.of();
		}

		debtors.sort(LARGEST_FIRST);
		creditors.sort(LARGEST_FIRST);

		BigDecimal expectedTotalDebt = MoneyPolicy.sum(debtors.stream().map(BalanceNode::amount).toList());
		List<SimplifiedDebt> transfers = new ArrayList<>();

		// Pass 1: Cancel exact-amount debtor/creditor pairs directly to avoid splitting equal obligations.
		Map<UUID, BalanceNode> unmatchedCreditorsById = new HashMap<>();
		for (BalanceNode creditor : creditors) {
			unmatchedCreditorsById.put(creditor.userId(), creditor);
		}

		List<BalanceNode> remainingDebtors = new ArrayList<>();
		for (BalanceNode debtor : debtors) {
			BalanceNode exactMatch = creditors.stream()
					.filter(c -> unmatchedCreditorsById.containsKey(c.userId()))
					.filter(c -> c.amount().compareTo(debtor.amount()) == 0)
					.findFirst()
					.orElse(null);
			if (exactMatch != null) {
				unmatchedCreditorsById.remove(exactMatch.userId());
				transfers.add(new SimplifiedDebt(debtor.userId(), exactMatch.userId(), debtor.amount()));
			} else {
				remainingDebtors.add(debtor);
			}
		}

		// Pass 2: Deterministically settle remaining balances largest-debtor with largest-creditor.
		PriorityQueue<BalanceNode> debtorQueue = new PriorityQueue<>(LARGEST_FIRST);
		debtorQueue.addAll(remainingDebtors);

		PriorityQueue<BalanceNode> creditorQueue = new PriorityQueue<>(LARGEST_FIRST);
		creditorQueue.addAll(unmatchedCreditorsById.values());

		while (!debtorQueue.isEmpty() && !creditorQueue.isEmpty()) {
			BalanceNode debtor = debtorQueue.poll();
			BalanceNode creditor = creditorQueue.poll();

			BigDecimal transferAmount = MoneyPolicy.round(debtor.amount().min(creditor.amount()));
			if (transferAmount.compareTo(MoneyPolicy.ZERO) > 0) {
				transfers.add(new SimplifiedDebt(debtor.userId(), creditor.userId(), transferAmount));
			}

			BigDecimal debtorRemaining = MoneyPolicy.round(debtor.amount().subtract(transferAmount));
			BigDecimal creditorRemaining = MoneyPolicy.round(creditor.amount().subtract(transferAmount));

			if (debtorRemaining.compareTo(MoneyPolicy.ZERO) > 0) {
				debtorQueue.offer(new BalanceNode(debtor.userId(), debtorRemaining));
			}
			if (creditorRemaining.compareTo(MoneyPolicy.ZERO) > 0) {
				creditorQueue.offer(new BalanceNode(creditor.userId(), creditorRemaining));
			}
		}

		if (!debtorQueue.isEmpty() || !creditorQueue.isEmpty()) {
			throw new IllegalStateException("Debt simplification ended with unsettled balances");
		}

		BigDecimal simplifiedTotal = MoneyPolicy.sum(transfers.stream().map(SimplifiedDebt::amount).toList());
		if (simplifiedTotal.compareTo(expectedTotalDebt) != 0) {
			throw new IllegalStateException(
					"Simplified debt total (" + simplifiedTotal + ") does not match total debt (" + expectedTotalDebt + ")"
			);
		}

		transfers.sort(TRANSFER_ORDER);
		return List.copyOf(transfers);
	}

	private record BalanceNode(UUID userId, BigDecimal amount) {
	}

	public record SimplifiedDebt(UUID fromUserId, UUID toUserId, BigDecimal amount) {
	}
}
