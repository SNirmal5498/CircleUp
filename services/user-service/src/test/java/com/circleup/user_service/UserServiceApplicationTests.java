package com.circleup.user_service;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Structural smoke test for the application entry point.
 *
 * A full @SpringBootTest context load requires a live PostgreSQL connection
 * (datasource + Flyway + Hibernate validate), which ordinary unit test runs
 * must not depend on. We therefore assert the entry point is correctly
 * declared; integration against the shared database is performed as a
 * separate, explicitly approved step.
 */
class UserServiceApplicationTests {

    @Test
    void applicationClassIsAnnotatedAsSpringBootApplication() {
        SpringBootApplication annotation =
                UserServiceApplication.class.getAnnotation(SpringBootApplication.class);
        assertNotNull(annotation, "Entry point must carry @SpringBootApplication");
    }

    @Test
    void applicationClassHasMainMethod() throws NoSuchMethodException {
        assertNotNull(UserServiceApplication.class
                .getDeclaredMethod("main", String[].class));
    }
}
