package com.circleup.expense.api;

import com.circleup.expense.api.dto.ExpenseRequest;
import com.circleup.expense.api.dto.ExpenseResponse;
import com.circleup.expense.domain.Expense;
import com.circleup.expense.security.AuthenticatedUserSupport;
import com.circleup.expense.service.ExpenseAccessPolicy;
import com.circleup.expense.service.ExpenseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {

	private final ExpenseService expenseService;
	private final ExpenseAccessPolicy accessPolicy;

	public ExpenseController(ExpenseService expenseService, ExpenseAccessPolicy accessPolicy) {
		this.expenseService = expenseService;
		this.accessPolicy = accessPolicy;
	}

	@PostMapping
	public ResponseEntity<ExpenseResponse> createExpense(
			@Valid @RequestBody ExpenseRequest request,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		accessPolicy.assertCanAccessGroup(actorId, request.groupId());

		Expense expense = expenseService.createExpense(request.toCommand());
		return ResponseEntity
				.status(HttpStatus.CREATED)
				.body(ExpenseResponse.from(expense));
	}

	@GetMapping("/{id}")
	public ResponseEntity<ExpenseResponse> getExpense(
			@PathVariable UUID id,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		Expense expense = expenseService.getExpense(id);
		accessPolicy.assertCanAccessGroup(actorId, expense.getGroupId());

		return ResponseEntity.ok(ExpenseResponse.from(expense));
	}

	@GetMapping("/group/{groupId}")
	public ResponseEntity<List<ExpenseResponse>> getExpensesForGroup(
			@PathVariable UUID groupId,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		accessPolicy.assertCanAccessGroup(actorId, groupId);

		List<ExpenseResponse> expenses = expenseService
				.getExpensesForGroup(groupId)
				.stream()
				.map(ExpenseResponse::from)
				.toList();

		return ResponseEntity.ok(expenses);
	}

	@PutMapping("/{id}")
	public ResponseEntity<ExpenseResponse> updateExpense(
			@PathVariable UUID id,
			@Valid @RequestBody ExpenseRequest request,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		Expense existing = expenseService.getExpense(id);
		accessPolicy.assertCanAccessGroup(actorId, existing.getGroupId());

		Expense expense = expenseService.updateExpense(id, request.toCommand());
		return ResponseEntity.ok(ExpenseResponse.from(expense));
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deleteExpense(
			@PathVariable UUID id,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		Expense existing = expenseService.getExpense(id);
		accessPolicy.assertCanAccessGroup(actorId, existing.getGroupId());

		expenseService.deleteExpense(id);
		return ResponseEntity.noContent().build();
	}
}
