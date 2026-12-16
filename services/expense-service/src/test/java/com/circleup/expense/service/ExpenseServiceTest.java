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
}
