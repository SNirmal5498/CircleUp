package com.circleup.user_service.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.entity.User;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserNotFoundException;
import com.circleup.user_service.repository.UserRepository;

/**
 * Business layer for user profiles.
 *
 * Responsibilities:
 * - translate DTOs to/from the User entity,
 * - enforce profile-level rules (email uniqueness safeguard),
 * - decide how identifiers are generated (UUID string),
 * and nothing else. HTTP concerns live in the controller layer.
 */
@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public UserResponseDTO getUserById(String userId) {
        return toResponse(requireUser(userId));
    }

    @Transactional
    public UserResponseDTO createUser(UserCreateRequestDTO request) {
        String requestedId = request.userId() != null ? request.userId().trim() : null;
        if (requestedId != null && !requestedId.isEmpty()) {
            User existingById = userRepository.findById(requestedId).orElse(null);
            if (existingById != null) {
                return toResponse(existingById);
            }
        }

        userRepository.findByEmail(request.email())
                .ifPresent(existing -> {
                    throw new EmailAlreadyInUseException(request.email());
                });

        User user = new User();
        user.setUserId(
                requestedId != null && !requestedId.isEmpty()
                        ? requestedId
                        : UUID.randomUUID().toString());
        user.setFullName(request.fullName());
        user.setEmail(request.email());
        user.setBio(request.bio());
        user.setProfileImage(request.profileImage());
        return toResponse(userRepository.save(user));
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
