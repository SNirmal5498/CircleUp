package com.circleup.expense.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Represents one group member's share of an {@link Expense}.
 */
@Entity
@Table(name = "expense_splits", schema = "expense_service")
public class ExpenseSplit {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@NotNull(message = "Expense reference is required")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "expense_id", nullable = false)
	private Expense expense;

	@NotNull(message = "User ID is required")
	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@NotNull(message = "Share amount is required")
	@DecimalMin(value = "0.00", message = "Share amount must not be negative")
	@Digits(integer = 12, fraction = 2, message = "Share amount must have at most 12 integer digits and 2 decimal places")
	@Column(name = "share_amount", nullable = false, precision = 14, scale = 2)
	private BigDecimal shareAmount;

	@NotNull(message = "Paid amount is required")
	@DecimalMin(value = "0.00", message = "Paid amount must not be negative")
	@Digits(integer = 12, fraction = 2, message = "Paid amount must have at most 12 integer digits and 2 decimal places")
	@Column(name = "paid_amount", nullable = false, precision = 14, scale = 2)
	private BigDecimal paidAmount = MoneyPolicy.ZERO;

	@DecimalMin(value = "0.00", message = "Share percentage must not be negative")
	@DecimalMax(value = "100.00", message = "Share percentage must not exceed 100.00")
	@Digits(integer = 3, fraction = 2, message = "Share percentage must have at most 3 integer digits and 2 decimal places")
	@Column(name = "share_percentage", precision = 5, scale = 2)
	private BigDecimal sharePercentage;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ExpenseSplit() {
	}

	public ExpenseSplit(UUID userId, BigDecimal shareAmount) {
		this(userId, shareAmount, MoneyPolicy.ZERO, null);
	}

	public ExpenseSplit(UUID userId, BigDecimal shareAmount, BigDecimal paidAmount, BigDecimal sharePercentage) {
		this.userId = userId;
		this.shareAmount = shareAmount == null ? null : MoneyPolicy.round(shareAmount);
		this.paidAmount = paidAmount == null ? MoneyPolicy.ZERO : MoneyPolicy.round(paidAmount);
		this.sharePercentage = sharePercentage == null ? null : MoneyPolicy.round(sharePercentage);
	}

	@PrePersist
	void onCreate() {
		if (this.createdAt == null) {
			this.createdAt = Instant.now();
		}
		if (this.shareAmount != null) {
			this.shareAmount = MoneyPolicy.round(this.shareAmount);
		}
		if (this.paidAmount == null) {
			this.paidAmount = MoneyPolicy.ZERO;
		} else {
			this.paidAmount = MoneyPolicy.round(this.paidAmount);
		}
		if (this.sharePercentage != null) {
			this.sharePercentage = MoneyPolicy.round(this.sharePercentage);
		}
	}

	void assignExpense(Expense expense) {
		this.expense = expense;
	}

	public UUID getId() {
		return id;
	}

	public Expense getExpense() {
		return expense;
	}

	public UUID getUserId() {
		return userId;
	}

	public void setUserId(UUID userId) {
		this.userId = userId;
	}

	public BigDecimal getShareAmount() {
		return shareAmount;
	}

	public void setShareAmount(BigDecimal shareAmount) {
		this.shareAmount = shareAmount == null ? null : MoneyPolicy.round(shareAmount);
	}

	public BigDecimal getPaidAmount() {
		return paidAmount;
	}

	public void setPaidAmount(BigDecimal paidAmount) {
		this.paidAmount = paidAmount == null ? MoneyPolicy.ZERO : MoneyPolicy.round(paidAmount);
	}

	public BigDecimal getSharePercentage() {
		return sharePercentage;
	}

	public void setSharePercentage(BigDecimal sharePercentage) {
		this.sharePercentage = sharePercentage == null ? null : MoneyPolicy.round(sharePercentage);
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
