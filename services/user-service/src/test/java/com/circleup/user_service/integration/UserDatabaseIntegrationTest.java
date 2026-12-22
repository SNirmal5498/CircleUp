package com.circleup.user_service.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.entity.User;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserAlreadyExistsException;
import com.circleup.user_service.exception.UserNotFoundException;
import com.circleup.user_service.repository.UserRepository;
import com.circleup.user_service.security.JwtProperties;
import com.circleup.user_service.service.UserService;

/**
 * REAL PostgreSQL integration tests for the User Service.
 *
 * Activation rules (deliberate):
 * - They run ONLY when LOCAL_DB_NAME, LOCAL_DB_PASSWORD and
 *   CIRCLEUP_JWT_SECRET are present in the environment, i.e. only for an
 *   explicitly configured LOCAL database. A plain 'mvnw test' keeps working
 *   offline and never touches any shared Render database; the tests report as
 *   skipped instead of failing.
 * - They activate the 'local' profile so application-local.properties is used.
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
@EnabledIf("hasValidLocalIntegrationEnvironment")
class UserDatabaseIntegrationTest {

    static boolean hasValidLocalIntegrationEnvironment() {
        return hasValidLocalIntegrationEnvironment(
                System.getenv("LOCAL_DB_NAME"),
                System.getenv("LOCAL_DB_PASSWORD"),
                System.getenv("CIRCLEUP_JWT_SECRET"));
    }

    static boolean hasValidLocalIntegrationEnvironment(
            String dbName, String dbPassword, String jwtSecret) {
        return dbName != null && !dbName.isBlank()
                && dbPassword != null && !dbPassword.isBlank()
                && jwtSecret != null && !jwtSecret.isBlank()
                && jwtSecret.getBytes(StandardCharsets.UTF_8).length >= JwtProperties.MIN_SECRET_BYTES;
    }

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    private String uniqueUserId() {
        return UUID.randomUUID().toString();
    }

    private String uniqueEmail() {
        return "it-" + UUID.randomUUID() + "@example.test";
    }

    @Test
    void createUserPersistsRealDatabaseRecord() {
        String userId = uniqueUserId();
        UserResponseDTO created = userService.createUser(userId, new UserCreateRequestDTO(
                "Integration Alice", uniqueEmail(), "integration bio", "alice.png"));

        assertEquals(userId, created.userId());

        Optional<User> stored = userRepository.findById(userId);
        assertTrue(stored.isPresent(), "Row must exist in PostgreSQL after save");
        assertEquals("Integration Alice", stored.get().getFullName());
        assertEquals(created.email(), stored.get().getEmail());
        assertEquals("integration bio", stored.get().getBio());
    }

    @Test
    void retrieveSavedUserByIdThroughService() {
        String userId = uniqueUserId();
        UserResponseDTO created = userService.createUser(userId, new UserCreateRequestDTO(
                "Integration Bob", uniqueEmail(), null, null));

        UserResponseDTO loaded = userService.getUserById(userId);

        assertEquals(created.userId(), loaded.userId());
        assertEquals("Integration Bob", loaded.fullName());
        assertEquals(created.email(), loaded.email());
    }

    @Test
    void findSavedUserByEmailThroughRepository() {
        String email = uniqueEmail();
        userService.createUser(uniqueUserId(),
                new UserCreateRequestDTO("Integration Carol", email, null, null));

        Optional<User> found = userRepository.findByEmail(email);

        assertTrue(found.isPresent(), "findByEmail must hit the real users table");
        assertEquals(email, found.get().getEmail());
    }

    @Test
    void updateUserChangesStoredRecordAndPreservesUnspecifiedFields() {
        String userId = uniqueUserId();
        userService.createUser(userId, new UserCreateRequestDTO(
                "Integration Dave", uniqueEmail(), "original bio", "dave.png"));

        UserResponseDTO updated = userService.updateUser(userId,
                new UserUpdateRequestDTO("Integration Dave II", null, null));

        assertEquals("Integration Dave II", updated.fullName());

        User stored = userRepository.findById(userId).orElseThrow();
        assertEquals("Integration Dave II", stored.getFullName(), "UPDATE must reach PostgreSQL");
        assertEquals("original bio", stored.getBio(), "Null field must keep stored value");
    }

    @Test
    void duplicateUserIdIsRejected() {
        String userId = uniqueUserId();
        userService.createUser(userId,
                new UserCreateRequestDTO("Integration Frank", uniqueEmail(), null, null));

        assertThrows(UserAlreadyExistsException.class, () -> userService.createUser(userId,
                new UserCreateRequestDTO("Integration Frank Two", uniqueEmail(), null, null)));
    }

    @Test
    void duplicateEmailIsRejectedBeforeSecondRowExists() {
        String email = uniqueEmail();
        userService.createUser(uniqueUserId(),
                new UserCreateRequestDTO("Integration Eve", email, null, null));

        assertThrows(EmailAlreadyInUseException.class, () -> userService.createUser(uniqueUserId(),
                new UserCreateRequestDTO("Integration Eve Two", email, null, null)));

        assertEquals(1, userRepository.findByEmail(email).stream().count());
    }

    @Test
    void missingUserProducesNotFound() {
        assertThrows(UserNotFoundException.class,
                () -> userService.getUserById("no-such-user-" + UUID.randomUUID()));
    }
}
