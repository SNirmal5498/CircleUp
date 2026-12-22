package com.circleup.expense.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable historical record of a settlement payment from a debtor to a creditor.
 */
@Entity
@Table(name = "settlements", schema = "expense_service")
public class Settlement {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@NotNull(message = "Group ID is required")
	@Column(name = "group_id", nullable = false, updatable = false)
	private UUID groupId;

	@NotNull(message = "From user ID is required")
	@Column(name = "from_user_id", nullable = false, updatable = false)
	private UUID fromUserId;

	@NotNull(message = "To user ID is required")
	@Column(name = "to_user_id", nullable = false, updatable = false)
	private UUID toUserId;

	@NotNull(message = "Settlement amount is required")
	@DecimalMin(value = "0.01", message = "Settlement amount must be at least 0.01")
	@Digits(integer = 12, fraction = 2, message = "Settlement amount must have at most 12 integer digits and 2 decimal places")
	@Column(name = "amount", nullable = false, updatable = false, precision = 14, scale = 2)
	private BigDecimal amount;

	@NotNull(message = "Settlement status is required")
	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, updatable = false, length = 20)
	private SettlementStatus status;

	@Size(max = 255, message = "Settlement note must not exceed 255 characters")
	@Column(name = "note", updatable = false, length = 255)
	private String note;

	@Size(max = 100, message = "Idempotency key must not exceed 100 characters")
	@Column(name = "idempotency_key", updatable = false, length = 100)
	private String idempotencyKey;

	@Column(name = "recorded_by_user_id", updatable = false)
	private UUID recordedByUserId;

	@Column(name = "settled_at", nullable = false, updatable = false)
	private Instant settledAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Settlement() {
	}

	public Settlement(
			UUID groupId,
			UUID fromUserId,
			UUID toUserId,
			BigDecimal amount,
			SettlementStatus status,
			String note,
			String idempotencyKey,
			UUID recordedByUserId,
			Instant settledAt) {
		this.groupId = groupId;
		this.fromUserId = fromUserId;
		this.toUserId = toUserId;
		this.amount = amount == null ? null : MoneyPolicy.round(amount);
		this.status = status;
		this.note = note;
		this.idempotencyKey = idempotencyKey;
		this.recordedByUserId = recordedByUserId;
		this.settledAt = settledAt;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (this.createdAt == null) {
			this.createdAt = now;
		}
		if (this.settledAt == null) {
			this.settledAt = now;
		}
		if (this.amount != null) {
			this.amount = MoneyPolicy.round(this.amount);
		}
	}

	public UUID getId() {
		return id;
	}

	public UUID getGroupId() {
		return groupId;
	}

	public UUID getFromUserId() {
		return fromUserId;
	}

	public UUID getToUserId() {
		return toUserId;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public SettlementStatus getStatus() {
		return status;
	}

	public String getNote() {
		return note;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public UUID getRecordedByUserId() {
		return recordedByUserId;
	}

	public Instant getSettledAt() {
		return settledAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
