package com.circleup.auth.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduling only when the transactional email outbox worker is active.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
		prefix = "circleup.email-outbox",
		name = "worker-enabled",
		havingValue = "true",
		matchIfMissing = true
)
public class OutboxSchedulingConfig {
}
