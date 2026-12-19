package com.circleup.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Auth Service user credential entity mapped to auth.users.
 * Stores only authentication identity and BCrypt hash; profile attributes live in User Service.
 */
@Entity
@Table(name = "users", schema = "auth")
public class AuthUser {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "email", nullable = false, unique = true, length = 255)
	private String email;

	@Column(name = "password_hash", nullable = false, length = 255)
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false, length = 50)
	private PlatformRole role = PlatformRole.ROLE_USER;

	@Column(name = "enabled", nullable = false)
	private boolean enabled = true;

	@Column(name = "email_verified", nullable = false)
	private boolean emailVerified = false;

	@Column(name = "token_version", nullable = false)
	private long tokenVersion = 0L;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected AuthUser() {
	}

	public AuthUser(String email, String passwordHash, PlatformRole role) {
		this.email = email;
		this.passwordHash = passwordHash;
		this.role = role != null ? role : PlatformRole.ROLE_USER;
		this.enabled = true;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (createdAt == null) {
			createdAt = now;
		}
		if (updatedAt == null) {
			updatedAt = now;
		}
		if (role == null) {
			role = PlatformRole.ROLE_USER;
		}
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}

	public PlatformRole getRole() {
		return role;
	}

	public void setRole(PlatformRole role) {
		this.role = role;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public boolean isEmailVerified() {
		return emailVerified;
	}

	public void setEmailVerified(boolean emailVerified) {
		this.emailVerified = emailVerified;
	}

	public long getTokenVersion() {
		return tokenVersion;
	}

	public long incrementTokenVersion() {
		this.tokenVersion += 1L;
		return this.tokenVersion;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	@Override
	public String toString() {
		return "AuthUser{"
				+ "id=" + id
				+ ", email='" + email + '\''
				+ ", role=" + role
				+ ", enabled=" + enabled
				+ ", emailVerified=" + emailVerified
				+ ", createdAt=" + createdAt
				+ ", updatedAt=" + updatedAt
				+ '}';
	}
}
