package com.circleup.expense.repository;

import com.circleup.expense.domain.Expense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Expense} records.
 */
public interface ExpenseRepository extends JpaRepository<Expense, UUID> {

	List<Expense> findByGroupIdOrderByExpenseDateDescCreatedAtDesc(UUID groupId);

	Optional<Expense> findByIdAndGroupId(UUID id, UUID groupId);
}
