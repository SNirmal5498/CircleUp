package com.circleup.expense.service;

import com.circleup.expense.domain.Expense;
import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;
import com.circleup.expense.domain.SplitType;
import com.circleup.expense.repository.ExpenseSplitRepository;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ExpenseServiceTest {

	@Autowired
	private ExpenseService expenseService;

	@Autowired
	private ExpenseSplitRepository expenseSplitRepository;

	@Test
	void createEqualExpensePersistsExpenseAndBalancedSplits() {
		UUID groupId = UUID.randomUUID();
		UUID payerId = UUID.randomUUID();
		UUID member2Id = UUID.randomUUID();
		UUID member3Id = UUID.randomUUID();

		Expense saved = expenseService.createEqualExpense(
				groupId,
				"  Grocery run  ",
				new BigDecimal("100.00"),
				payerId,
				LocalDate.of(2026, 12, 16),
				List.of(payerId, member2Id, member3Id)
		);

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getDescription()).isEqualTo("Grocery run");
		assertThat(saved.getSplitType()).isEqualTo(SplitType.EQUAL);
		assertThat(saved.getTotalAmount()).isEqualTo("100.00");
		assertThat(saved.getSplits()).hasSize(3);

		List<ExpenseSplit> persistedSplits = expenseSplitRepository.findByExpenseId(saved.getId());
		assertThat(persistedSplits).hasSize(3);
		BigDecimal sum = MoneyPolicy.sum(persistedSplits.stream().map(ExpenseSplit::getShareAmount).toList());
		assertThat(sum).isEqualByComparingTo("100.00");

		List<Expense> groupExpenses = expenseService.getExpensesForGroup(groupId);
		assertThat(groupExpenses).hasSize(1);
		assertThat(groupExpenses.get(0).getId()).isEqualTo(saved.getId());
	}

	@Test
	void getExpenseThrowsWhenNotFound() {
		UUID missingId = UUID.randomUUID();

		assertThatThrownBy(() -> expenseService.getExpense(missingId))
				.isInstanceOf(ExpenseNotFoundException.class)
				.hasMessageContaining(missingId.toString());
	}

	@Test
	void createEqualExpenseRejectsBlankDescription() {
		UUID groupId = UUID.randomUUID();
		UUID payerId = UUID.randomUUID();

		assertThatThrownBy(() -> expenseService.createEqualExpense(
				groupId,
				"   ",
				new BigDecimal("25.00"),
				payerId,
				LocalDate.of(2026, 12, 16),
				List.of(payerId)
		)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void createFixedExpensePersistsCustomSharesAndValidatesSum() {
		UUID groupId = UUID.randomUUID();
		UUID payerId = UUID.randomUUID();
		UUID member2Id = UUID.randomUUID();

		Expense saved = expenseService.createFixedExpense(
				groupId,
				"Dinner",
				new BigDecimal("120.00"),
				payerId,
				LocalDate.of(2026, 12, 17),
				List.of(
						new FixedSplitShare(payerId, new BigDecimal("70.00")),
						new FixedSplitShare(member2Id, new BigDecimal("50.00"))
				)
		);

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getSplitType()).isEqualTo(SplitType.FIXED);
		List<ExpenseSplit> persisted = expenseSplitRepository.findByExpenseId(saved.getId());
		assertThat(persisted).hasSize(2);
		assertThat(MoneyPolicy.sum(persisted.stream().map(ExpenseSplit::getShareAmount).toList()))
				.isEqualByComparingTo("120.00");
	}

	@Test
	void createPercentageExpensePersistsRoundedSharesAndPercentages() {
		UUID groupId = UUID.randomUUID();
		UUID payerId = UUID.randomUUID();
		UUID member2Id = UUID.randomUUID();
		UUID member3Id = UUID.randomUUID();

		Expense saved = expenseService.createPercentageExpense(
				groupId,
				"Hotel booking",
				new BigDecimal("10.00"),
				payerId,
				LocalDate.of(2026, 12, 17),
				List.of(
						new PercentageSplitShare(payerId, new BigDecimal("33.33")),
						new PercentageSplitShare(member2Id, new BigDecimal("33.33")),
						new PercentageSplitShare(member3Id, new BigDecimal("33.34"))
				)
		);

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getSplitType()).isEqualTo(SplitType.PERCENTAGE);
		List<ExpenseSplit> persisted = expenseSplitRepository.findByExpenseId(saved.getId());
		assertThat(persisted).hasSize(3);
		assertThat(MoneyPolicy.sum(persisted.stream().map(ExpenseSplit::getShareAmount).toList()))
				.isEqualByComparingTo("10.00");
		assertThat(MoneyPolicy.sum(persisted.stream().map(ExpenseSplit::getSharePercentage).toList()))
				.isEqualByComparingTo("100.00");
	}

	@Test
	void createCustomExpensePersistsManualSharesAgainstV2Schema() {
		UUID groupId = UUID.randomUUID();
		UUID payerId = UUID.randomUUID();
		UUID member2Id = UUID.randomUUID();
		UUID member3Id = UUID.randomUUID();

		Expense saved = expenseService.createCustomExpense(
				groupId,
				"Movie tickets and snacks",
				new BigDecimal("180.00"),
				payerId,
				LocalDate.of(2026, 12, 18),
				List.of(
						new CustomSplitShare(payerId, new BigDecimal("100.00")),
						new CustomSplitShare(member2Id, new BigDecimal("55.50")),
						new CustomSplitShare(member3Id, new BigDecimal("24.50"))
				)
		);

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getSplitType()).isEqualTo(SplitType.CUSTOM);
		List<ExpenseSplit> persisted = expenseSplitRepository.findByExpenseId(saved.getId());
		assertThat(persisted).hasSize(3);
		assertThat(MoneyPolicy.sum(persisted.stream().map(ExpenseSplit::getShareAmount).toList()))
				.isEqualByComparingTo("180.00");
	}
}
