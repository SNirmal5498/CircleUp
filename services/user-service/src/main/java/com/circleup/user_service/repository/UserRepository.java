package com.circleup.user_service.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.circleup.user_service.entity.User;

/**
 * Data-access interface for the users table.
 *
 * Spring Data JPA generates the SQL for the inherited methods
 * (findById, save, ...) at startup. We only declare queries that the
 * business layer actually needs, such as the soft email uniqueness check
 * and authenticated user search for group invitations.
 */
public interface UserRepository extends JpaRepository<User, String> {

    /** Used to reject profile creation for an email that already exists. */
    Optional<User> findByEmail(String email);

    @Query("""
            SELECT u FROM User u
            WHERE u.userId <> :excludeUserId
              AND (LOWER(u.fullName) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%')))
            ORDER BY u.fullName ASC, u.email ASC
            """)
    List<User> searchByNameOrEmailExcludingUser(
            @Param("query") String query,
            @Param("excludeUserId") String excludeUserId,
            Pageable pageable);
}
