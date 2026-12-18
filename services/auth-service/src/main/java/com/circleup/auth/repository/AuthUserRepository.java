package com.circleup.auth.repository;

import com.circleup.auth.model.AuthUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for AuthUser credentials in the auth schema.
 */
public interface AuthUserRepository extends JpaRepository<AuthUser, UUID> {

	Optional<AuthUser> findByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCase(String email);
}
