package com.circleup.user_service.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.entity.User;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserNotFoundException;
import com.circleup.user_service.repository.UserRepository;
import com.circleup.user_service.service.UserService;

/**
 * REAL PostgreSQL integration tests for the User Service.
 *
 * Activation rules (deliberate):
 * - They run ONLY when LOCAL_DB_NAME and LOCAL_DB_PASSWORD are present in the
 *   environment, i.e. only for an explicitly configured LOCAL database. A plain
 *   'mvnw test' therefore keeps working offline and never touches any shared
 *   Render database; the tests report as skipped instead of failing.
 * - They activate the 'local' profile so application-local.properties is used.
 *
 * Isolation:
 * - @SpringBootTest boots the full application context (datasource pool,
 *   Flyway, Hibernate validate, MVC layers) against that local database.
 * - @Transactional wraps every test in a transaction that is rolled back at
 *   the end, so scenarios never leave rows behind and remain repeatable.
 *
 * What each test proves beyond the Mockito unit tests: that Flyway really
 * created user_service.users, that Hibernate validation really passes against
 * the live table, and that repository/service calls produce real SQL executed
 * by real PostgreSQL.
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
@EnabledIfEnvironmentVariable(named = "LOCAL_DB_NAME", matches = ".+")
@EnabledIfEnvironmentVariable(named = "LOCAL_DB_PASSWORD", matches = ".+")
class UserDatabaseIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    /** Unique per run, so repeated executions never collide on stored rows. */
    private String uniqueEmail() {
        return "it-" + UUID.randomUUID() + "@example.test";
    }

    @Test
    void createUserPersistsRealDatabaseRecord() {
        UserResponseDTO created = userService.createUser(new UserCreateRequestDTO(
                "Integration Alice", uniqueEmail(), "integration bio", "alice.png"));

        assertNotNull(created.userId());

        Optional<User> stored = userRepository.findById(created.userId());
        assertTrue(stored.isPresent(), "Row must exist in PostgreSQL after save");
        assertEquals("Integration Alice", stored.get().getFullName());
        assertEquals(created.email(), stored.get().getEmail());
        assertEquals("integration bio", stored.get().getBio());
    }

    @Test
    void retrieveSavedUserByIdThroughService() {
        UserResponseDTO created = userService.createUser(new UserCreateRequestDTO(
                "Integration Bob", uniqueEmail(), null, null));

        UserResponseDTO loaded = userService.getUserById(created.userId());

        assertEquals(created.userId(), loaded.userId());
        assertEquals("Integration Bob", loaded.fullName());
        assertEquals(created.email(), loaded.email());
    }

    @Test
    void findSavedUserByEmailThroughRepository() {
        String email = uniqueEmail();
        userService.createUser(new UserCreateRequestDTO("Integration Carol", email, null, null));

        Optional<User> found = userRepository.findByEmail(email);

        assertTrue(found.isPresent(), "findByEmail must hit the real users table");
        assertEquals(email, found.get().getEmail());
    }

    @Test
    void updateUserChangesStoredRecordAndPreservesUnspecifiedFields() {
        UserResponseDTO created = userService.createUser(new UserCreateRequestDTO(
                "Integration Dave", uniqueEmail(), "original bio", "dave.png"));

        UserResponseDTO updated = userService.updateUser(created.userId(),
                new UserUpdateRequestDTO("Integration Dave II", null, null));

        assertEquals("Integration Dave II", updated.fullName());

        User stored = userRepository.findById(created.userId()).orElseThrow();
        assertEquals("Integration Dave II", stored.getFullName(), "UPDATE must reach PostgreSQL");
        assertEquals("original bio", stored.getBio(), "Null field must keep stored value");
    }

    @Test
    void duplicateEmailIsRejectedBeforeSecondRowExists() {
        String email = uniqueEmail();
        userService.createUser(new UserCreateRequestDTO("Integration Eve", email, null, null));

        assertThrows(EmailAlreadyInUseException.class, () -> userService.createUser(
                new UserCreateRequestDTO("Integration Eve Two", email, null, null)));

        assertEquals(1, userRepository.findByEmail(email).stream().count());
    }

    @Test
    void missingUserProducesNotFound() {
        assertThrows(UserNotFoundException.class,
                () -> userService.getUserById("no-such-user-" + UUID.randomUUID()));
    }
}
