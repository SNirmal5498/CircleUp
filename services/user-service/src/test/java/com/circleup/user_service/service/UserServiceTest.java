package com.circleup.user_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.entity.User;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserAlreadyExistsException;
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
    void createUserUsesAuthenticatedUserIdAndIgnoresClientUserId() {
        String authSub = UUID.randomUUID().toString();
        String clientSuppliedId = UUID.randomUUID().toString();
        when(userRepository.existsById(authSub)).thenReturn(false);
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserResponseDTO response = userService.createUser(authSub, new UserCreateRequestDTO(
                clientSuppliedId, "Bob", "new@example.com", "hello", "img.png"));

        assertEquals(authSub, response.userId(), "Profile userId must match authenticated JWT sub");
        assertEquals("Bob", response.fullName());
        assertEquals("new@example.com", response.email());
        verify(userRepository).saveAndFlush(any(User.class));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void createUserRejectsDuplicateProfileId() {
        String authSub = UUID.randomUUID().toString();
        when(userRepository.existsById(authSub)).thenReturn(true);

        assertThrows(UserAlreadyExistsException.class, () -> userService.createUser(authSub,
                new UserCreateRequestDTO("Bob", "bob@example.com", null, null)));

        verify(userRepository, never()).saveAndFlush(any(User.class));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void createUserRejectsEmailAlreadyStored() {
        String authSub = UUID.randomUUID().toString();
        when(userRepository.existsById(authSub)).thenReturn(false);
        when(userRepository.findByEmail("dup@example.com"))
                .thenReturn(Optional.of(storedUser("u9", "Dup", "dup@example.com")));

        assertThrows(EmailAlreadyInUseException.class, () -> userService.createUser(authSub,
                new UserCreateRequestDTO("Bob", "dup@example.com", null, null)));

        verify(userRepository, never()).saveAndFlush(any(User.class));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void createUserTranslatesPrimaryKeyCollisionToUserAlreadyExists() {
        String authSub = UUID.randomUUID().toString();
        when(userRepository.existsById(authSub)).thenReturn(false);
        when(userRepository.findByEmail("race@example.com")).thenReturn(Optional.empty());

        SQLException sqlException = new SQLException("duplicate key value violates unique constraint \"pk_users\"", "23505");
        ConstraintViolationException cve = new ConstraintViolationException(
                "could not execute statement", sqlException, "pk_users");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("duplicate pk", cve);
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(dive);

        assertThrows(UserAlreadyExistsException.class, () -> userService.createUser(authSub,
                new UserCreateRequestDTO("Alice", "race@example.com", null, null)));

        verify(userRepository).saveAndFlush(any(User.class));
    }

    @Test
    void createUserRethrowsUnrelatedDataIntegrityViolation() {
        String authSub = UUID.randomUUID().toString();
        when(userRepository.existsById(authSub)).thenReturn(false);
        when(userRepository.findByEmail("other@example.com")).thenReturn(Optional.empty());

        SQLException sqlException = new SQLException("other constraint failure", "23502");
        ConstraintViolationException cve = new ConstraintViolationException(
                "could not execute statement", sqlException, "some_other_constraint");
        DataIntegrityViolationException dive = new DataIntegrityViolationException("unrelated failure", cve);
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(dive);

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> userService.createUser(authSub,
                        new UserCreateRequestDTO("Alice", "other@example.com", null, null)));

        assertSame(dive, thrown, "Unrelated database integrity errors must be rethrown as-is");
        verify(userRepository).saveAndFlush(any(User.class));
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
