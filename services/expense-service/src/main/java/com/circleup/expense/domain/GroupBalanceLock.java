package com.circleup.expense.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Per-group row lock used to serialize concurrent settlement operations safely.
 */
@Entity
@Table(name = "group_balance_locks", schema = "expense_service")
public class GroupBalanceLock {

	@Id
	@Column(name = "group_id", nullable = false, updatable = false)
	private UUID groupId;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected GroupBalanceLock() {
	}

	public GroupBalanceLock(UUID groupId) {
		this.groupId = groupId;
		this.updatedAt = Instant.now();
	}

	@PrePersist
	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

	public UUID getGroupId() {
		return groupId;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
