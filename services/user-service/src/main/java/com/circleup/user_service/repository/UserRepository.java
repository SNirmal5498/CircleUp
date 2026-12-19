package com.circleup.user_service.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.circleup.user_service.entity.User;

/**
 * Data-access interface for the users table.
 *
 * Spring Data JPA generates the SQL for the inherited methods
 * (findById, save, ...) at startup. We only declare queries that the
 * business layer actually needs, such as the soft email uniqueness check.
 */
public interface UserRepository extends JpaRepository<User, String> {

    /** Used to reject profile creation for an email that already exists. */
    Optional<User> findByEmail(String email);
}
