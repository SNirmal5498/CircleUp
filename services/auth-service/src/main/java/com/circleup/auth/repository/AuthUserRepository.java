package com.circleup.auth.repository;

import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for AuthUser credentials in the auth schema.
 */
public interface AuthUserRepository extends JpaRepository<AuthUser, UUID>, JpaSpecificationExecutor<AuthUser> {

	Optional<AuthUser> findByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCase(String email);

	long countByRoleAndEnabledTrue(PlatformRole role);

	/**
	 * Acquires pessimistic write locks on all active accounts holding the given role,
	 * ordered deterministically by ID to prevent deadlocks during concurrent admin mutations.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT u FROM AuthUser u WHERE u.role = :role AND u.enabled = true ORDER BY u.id")
	List<AuthUser> findActiveByRoleForUpdate(@Param("role") PlatformRole role);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT u FROM AuthUser u WHERE u.id = :id")
	Optional<AuthUser> findByIdForUpdate(@Param("id") UUID id);
}
