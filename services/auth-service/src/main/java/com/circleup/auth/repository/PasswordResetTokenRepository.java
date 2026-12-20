package com.circleup.auth.repository;

import com.circleup.auth.model.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for hashed password reset tokens in auth.password_reset_tokens.
 */
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

	Optional<PasswordResetToken> findByTokenHash(String tokenHash);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE PasswordResetToken t
			SET t.consumedAt = :now
			WHERE t.tokenHash = :tokenHash
			  AND t.consumedAt IS NULL
			  AND t.expiresAt > :now
			""")
	int consumeActiveToken(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE PasswordResetToken t
			SET t.consumedAt = :now
			WHERE t.user.id = :userId
			  AND t.consumedAt IS NULL
			""")
	int invalidateActiveTokensForUser(@Param("userId") UUID userId, @Param("now") Instant now);
}
