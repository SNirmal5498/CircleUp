package com.circleup.expense.domain;

import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ExpenseDomainTest {

	private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

	@Autowired
	private EntityManager entityManager;

	@Test
	void splitTypeContainsExpectedValues() {
		assertThat(SplitType.values()).containsExactly(
				SplitType.EQUAL,
				SplitType.FIXED,
				SplitType.PERCENTAGE,
				SplitType.CUSTOM
		);
	}

	@Test
	void expenseValidationAcceptsValidModelAndRejectsInvalidTotalOrBlankDescription() {
		Expense valid = new Expense(
				UUID.randomUUID(),
				"Weekend dinner",
				new BigDecimal("100.00"),
				SplitType.EQUAL,
				UUID.randomUUID(),
				LocalDate.of(2026, 12, 15)
		);
		assertThat(validator.validate(valid)).isEmpty();
		assertThat(valid.getTotalAmount()).isEqualTo("100.00");

		Expense invalid = new Expense(
				UUID.randomUUID(),
				" ",
				BigDecimal.ZERO,
				SplitType.EQUAL,
				UUID.randomUUID(),
				LocalDate.of(2026, 12, 15)
		);
		Set<ConstraintViolation<Expense>> violations = validator.validate(invalid);
		assertThat(violations).hasSize(2);
	}

	@Test
	void expenseSplitValidationRejectsNegativeShareAmount() {
		Expense expense = new Expense(
				UUID.randomUUID(),
				"Cab fare",
				new BigDecimal("50.00"),
				SplitType.FIXED,
				UUID.randomUUID(),
				LocalDate.of(2026, 12, 15)
		);
		ExpenseSplit split = new ExpenseSplit(UUID.randomUUID(), new BigDecimal("-1.00"));
		expense.addSplit(split);

		Set<ConstraintViolation<ExpenseSplit>> violations = validator.validate(split);
		assertThat(violations).isNotEmpty();
	}

	@Test
	@Transactional
	void expenseAndSplitsPersistCleanlyAgainstFlywaySchema() {
		UUID groupId = UUID.randomUUID();
		UUID payerId = UUID.randomUUID();
		UUID member2Id = UUID.randomUUID();
		UUID member3Id = UUID.randomUUID();

		BigDecimal totalAmount = new BigDecimal("100.00");
		List<BigDecimal> shares = MoneyPolicy.splitEqually(totalAmount, 3);

		Expense expense = new Expense(
				groupId,
				"Team lunch",
				totalAmount,
				SplitType.EQUAL,
				payerId,
				LocalDate.of(2026, 12, 15)
		);
		expense.addSplit(new ExpenseSplit(payerId, shares.get(0), totalAmount, null));
		expense.addSplit(new ExpenseSplit(member2Id, shares.get(1), MoneyPolicy.ZERO, null));
		expense.addSplit(new ExpenseSplit(member3Id, shares.get(2), MoneyPolicy.ZERO, null));

		entityManager.persist(expense);
		entityManager.flush();
		UUID savedId = expense.getId();
		entityManager.clear();

		Expense reloaded = entityManager.find(Expense.class, savedId);
		assertThat(reloaded).isNotNull();
		assertThat(reloaded.getTotalAmount()).isEqualTo("100.00");
		assertThat(reloaded.getCreatedAt()).isNotNull();
		assertThat(reloaded.getUpdatedAt()).isNotNull();
		assertThat(reloaded.getSplits()).hasSize(3);

		BigDecimal reloadedShareSum = MoneyPolicy.sum(
				reloaded.getSplits().stream().map(ExpenseSplit::getShareAmount).toList()
		);
		assertThat(reloadedShareSum).isEqualByComparingTo("100.00");
	}
}
