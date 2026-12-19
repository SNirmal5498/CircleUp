package com.circleup.expense.repository;

import com.circleup.expense.domain.Expense;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Expense} records.
 */
public interface ExpenseRepository extends JpaRepository<Expense, UUID> {

	@EntityGraph(attributePaths = "splits")
	List<Expense> findByGroupIdOrderByExpenseDateDescCreatedAtDesc(UUID groupId);

	@EntityGraph(attributePaths = "splits")
	Optional<Expense> findWithSplitsById(UUID id);

	Optional<Expense> findByIdAndGroupId(UUID id, UUID groupId);
}
