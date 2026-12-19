package com.circleup.user_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.entity.User;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserNotFoundException;
import com.circleup.user_service.repository.UserRepository;

/**
 * Unit tests for the profile business rules. The repository is mocked, so
 * these tests never touch PostgreSQL.
 */
class UserServiceTest {

    private UserRepository userRepository;
    private UserService userService;

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        userService = new UserService(userRepository);
    }

    private User storedUser(String id, String fullName, String email) {
        User user = new User();
        user.setUserId(id);
        user.setFullName(fullName);
        user.setEmail(email);
        user.setBio("original bio");
        user.setProfileImage("original image");
        return user;
    }

    @Test
    void getUserByIdReturnsMappedDto() {
        when(userRepository.findById("u1"))
                .thenReturn(Optional.of(storedUser("u1", "Alice", "alice@example.com")));

        UserResponseDTO response = userService.getUserById("u1");

        assertEquals("u1", response.userId());
        assertEquals("Alice", response.fullName());
        assertEquals("alice@example.com", response.email());
        assertEquals("original bio", response.bio());
        assertEquals("original image", response.profileImage());
    }

    @Test
    void getUserByIdThrowsWhenMissing() {
        when(userRepository.findById("missing")).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class, () -> userService.getUserById("missing"));
    }

    @Test
    void createUserGeneratesIdAndPersistsFields() {
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserResponseDTO response = userService.createUser(new UserCreateRequestDTO(
                "Bob", "new@example.com", "hello", "img.png"));

        assertNotNull(response.userId(), "A new identifier must be generated");
        assertEquals("Bob", response.fullName());
        assertEquals("new@example.com", response.email());
        verify(userRepository).save(any(User.class));
    }

    @Test
    void createUserUsesExplicitAuthUserIdAndIsIdempotent() {
        User existing = storedUser("auth-uuid-1", "Alice", "alice@example.com");
        when(userRepository.findById("auth-uuid-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserResponseDTO first = userService.createUser(new UserCreateRequestDTO(
                "auth-uuid-1", "Alice", "alice@example.com", null, null));
        UserResponseDTO second = userService.createUser(new UserCreateRequestDTO(
                "auth-uuid-1", "Alice", "alice@example.com", null, null));

        assertEquals("auth-uuid-1", first.userId());
        assertEquals("auth-uuid-1", second.userId());
        verify(userRepository).save(any(User.class));
    }

    @Test
    void createUserRejectsEmailAlreadyStored() {
        when(userRepository.findByEmail("dup@example.com"))
                .thenReturn(Optional.of(storedUser("u9", "Dup", "dup@example.com")));

        assertThrows(EmailAlreadyInUseException.class, () -> userService.createUser(
                new UserCreateRequestDTO("Bob", "dup@example.com", null, null)));
    }

    @Test
    void updateUserChangesOnlyProvidedFields() {
        User existing = storedUser("u1", "Alice", "alice@example.com");
        when(userRepository.findById("u1")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserResponseDTO response = userService.updateUser("u1",
                new UserUpdateRequestDTO("Alice New", null, "new-image.png"));

        assertEquals("Alice New", response.fullName(), "Provided field must change");
        assertEquals("original bio", response.bio(), "Null field must stay unchanged");
        assertEquals("new-image.png", response.profileImage());
        assertEquals("alice@example.com", response.email(), "Email is not updatable here");
    }

    @Test
    void updateUserThrowsWhenUserMissing() {
        when(userRepository.findById("missing")).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class, () -> userService.updateUser("missing",
                new UserUpdateRequestDTO("X", null, null)));
    }
}
