package com.circleup.user_service.service;

import java.util.Locale;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.entity.User;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserAlreadyExistsException;
import com.circleup.user_service.exception.UserNotFoundException;
import com.circleup.user_service.repository.UserRepository;

/**
 * Business layer for user profiles.
 *
 * Responsibilities:
 * - translate DTOs to/from the User entity,
 * - persist new profiles under the verified Auth Service user ID (sub),
 * - reject duplicate profiles (same userId or email) with HTTP 409 exceptions,
 *   including concurrent races hitting the {@code pk_users} primary-key constraint,
 * - apply partial profile updates.
 */
@Service
public class UserService {

    static final String PRIMARY_KEY_CONSTRAINT = "pk_users";
    private static final String POSTGRES_UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public UserResponseDTO getUserById(String userId) {
        return toResponse(requireUser(userId));
    }

    @Transactional
    public UserResponseDTO createUser(String authenticatedUserId, UserCreateRequestDTO request) {
        if (userRepository.existsById(authenticatedUserId)) {
            throw new UserAlreadyExistsException(authenticatedUserId);
        }

        userRepository.findByEmail(request.email())
                .ifPresent(existing -> {
                    throw new EmailAlreadyInUseException(request.email());
                });

        User user = new User();
        user.setUserId(authenticatedUserId);
        user.setFullName(request.fullName());
        user.setEmail(request.email());
        user.setBio(request.bio());
        user.setProfileImage(request.profileImage());
        try {
            return toResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException ex) {
            if (isPrimaryKeyConflict(ex)) {
                throw new UserAlreadyExistsException(authenticatedUserId);
            }
            throw ex;
        }
    }

    @Transactional
    public UserResponseDTO updateUser(String userId, UserUpdateRequestDTO request) {
        User user = requireUser(userId);
        // Null means "leave unchanged" (see UserUpdateRequestDTO).
        if (request.fullName() != null) {
            user.setFullName(request.fullName());
        }
        if (request.bio() != null) {
            user.setBio(request.bio());
        }
        if (request.profileImage() != null) {
            user.setProfileImage(request.profileImage());
        }
        return toResponse(userRepository.save(user));
    }

    private boolean isPrimaryKeyConflict(DataIntegrityViolationException ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ConstraintViolationException cve) {
                String sqlState = cve.getSQLState();
                String constraintName = cve.getConstraintName();
                if (constraintName != null
                        && (sqlState == null || POSTGRES_UNIQUE_VIOLATION_SQL_STATE.equals(sqlState))) {
                    String normalized = constraintName.replace("\"", "").toLowerCase(Locale.ROOT);
                    if (normalized.equals(PRIMARY_KEY_CONSTRAINT)
                            || normalized.endsWith("." + PRIMARY_KEY_CONSTRAINT)) {
                        return true;
                    }
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private User requireUser(String userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
    }

    private UserResponseDTO toResponse(User user) {
        return new UserResponseDTO(
                user.getUserId(),
                user.getFullName(),
                user.getEmail(),
                user.getBio(),
                user.getProfileImage());
    }
}
