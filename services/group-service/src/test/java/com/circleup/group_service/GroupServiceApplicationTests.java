package com.circleup.group_service;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Structural smoke test (no Spring context, no database). A context load test
 * would require live PostgreSQL/Flyway, which ordinary unit runs must not.
 */
class GroupServiceApplicationTests {

    @Test
    void applicationClassIsAnnotatedAsSpringBootApplication() {
        assertNotNull(
                GroupServiceApplication.class.getAnnotation(SpringBootApplication.class),
                "Entry point must carry @SpringBootApplication");
    }
}
