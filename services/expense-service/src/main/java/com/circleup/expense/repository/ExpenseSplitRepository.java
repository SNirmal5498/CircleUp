package com.circleup.expense.repository;

import com.circleup.expense.domain.ExpenseSplit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ExpenseSplit} records.
 */
public interface ExpenseSplitRepository extends JpaRepository<ExpenseSplit, UUID> {

	List<ExpenseSplit> findByExpenseId(UUID expenseId);

	List<ExpenseSplit> findByUserId(UUID userId);
}
