package com.circleup.media.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables scheduled background tasks only when upload cleanup scheduling is enabled.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
		prefix = "circleup.media.cleanup",
		name = "enabled",
		havingValue = "true",
		matchIfMissing = true
)
public class SchedulingConfig {
}
