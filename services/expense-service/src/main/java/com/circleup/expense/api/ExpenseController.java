
package com.circleup.expense.api;

import com.circleup.expense.api.dto.ExpenseRequest;
import com.circleup.expense.api.dto.ExpenseResponse;
import com.circleup.expense.domain.Expense;
import com.circleup.expense.service.ExpenseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @PostMapping
    public ResponseEntity<ExpenseResponse> createExpense(
            @Valid @RequestBody ExpenseRequest request) {

        Expense expense = expenseService.createExpense(request.toCommand());

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ExpenseResponse.from(expense));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ExpenseResponse> getExpense(
            @PathVariable UUID id) {

        Expense expense = expenseService.getExpense(id);

        return ResponseEntity.ok(ExpenseResponse.from(expense));
    }

    @GetMapping("/group/{groupId}")
    public ResponseEntity<List<ExpenseResponse>> getExpensesForGroup(
            @PathVariable UUID groupId) {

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
            @Valid @RequestBody ExpenseRequest request) {

        Expense expense = expenseService.updateExpense(id, request.toCommand());

        return ResponseEntity.ok(ExpenseResponse.from(expense));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteExpense(
            @PathVariable UUID id) {

        expenseService.deleteExpense(id);

        return ResponseEntity.noContent().build();
    }
}
