package com.circleup.expense.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Represents a single group expense recorded in CircleUp.
 */
@Entity
@Table(name = "expenses", schema = "expense_service")
public class Expense {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@NotNull(message = "Group ID is required")
	@Column(name = "group_id", nullable = false)
	private UUID groupId;

	@NotBlank(message = "Expense description is required")
	@Size(max = 255, message = "Expense description must not exceed 255 characters")
	@Column(name = "description", nullable = false, length = 255)
	private String description;

	@NotNull(message = "Total amount is required")
	@DecimalMin(value = "0.01", message = "Total amount must be at least 0.01")
	@Digits(integer = 12, fraction = 2, message = "Total amount must have at most 12 integer digits and 2 decimal places")
	@Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
	private BigDecimal totalAmount;

	@NotNull(message = "Split type is required")
	@Enumerated(EnumType.STRING)
	@Column(name = "split_type", nullable = false, length = 20)
	private SplitType splitType;

	@NotNull(message = "Paid by user ID is required")
	@Column(name = "paid_by_user_id", nullable = false)
	private UUID paidByUserId;

	@NotNull(message = "Expense date is required")
	@Column(name = "expense_date", nullable = false)
	private LocalDate expenseDate;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@OneToMany(mappedBy = "expense", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<ExpenseSplit> splits = new ArrayList<>();

	protected Expense() {
	}

	public Expense(
			UUID groupId,
			String description,
			BigDecimal totalAmount,
			SplitType splitType,
			UUID paidByUserId,
			LocalDate expenseDate) {
		this.groupId = groupId;
		this.description = description;
		this.totalAmount = totalAmount == null ? null : MoneyPolicy.round(totalAmount);
		this.splitType = splitType;
		this.paidByUserId = paidByUserId;
		this.expenseDate = expenseDate;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (this.createdAt == null) {
			this.createdAt = now;
		}
		this.updatedAt = now;
		if (this.totalAmount != null) {
			this.totalAmount = MoneyPolicy.round(this.totalAmount);
		}
	}

	@PreUpdate
	void onUpdate() {
		this.updatedAt = Instant.now();
		if (this.totalAmount != null) {
			this.totalAmount = MoneyPolicy.round(this.totalAmount);
		}
	}

	public void addSplit(ExpenseSplit split) {
		if (split == null) {
			throw new IllegalArgumentException("Expense split must not be null");
		}
		split.assignExpense(this);
		this.splits.add(split);
	}

	public void removeSplit(ExpenseSplit split) {
		if (split != null && this.splits.remove(split)) {
			split.assignExpense(null);
		}
	}

	public void clearSplits() {
		for (ExpenseSplit split : this.splits) {
			split.assignExpense(null);
		}
		this.splits.clear();
	}

	public UUID getId() {
		return id;
	}

	public UUID getGroupId() {
		return groupId;
	}

	public void setGroupId(UUID groupId) {
		this.groupId = groupId;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public BigDecimal getTotalAmount() {
		return totalAmount;
	}

	public void setTotalAmount(BigDecimal totalAmount) {
		this.totalAmount = totalAmount == null ? null : MoneyPolicy.round(totalAmount);
	}

	public SplitType getSplitType() {
		return splitType;
	}

	public void setSplitType(SplitType splitType) {
		this.splitType = splitType;
	}

	public UUID getPaidByUserId() {
		return paidByUserId;
	}

	public void setPaidByUserId(UUID paidByUserId) {
		this.paidByUserId = paidByUserId;
	}

	public LocalDate getExpenseDate() {
		return expenseDate;
	}

	public void setExpenseDate(LocalDate expenseDate) {
		this.expenseDate = expenseDate;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public List<ExpenseSplit> getSplits() {
		return Collections.unmodifiableList(splits);
	}
}
