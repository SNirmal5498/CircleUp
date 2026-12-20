package com.circleup.auth.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxSchedulingConfigTest {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(OutboxSchedulingConfig.class);

	@Test
	void schedulingConfigEnabledByDefaultAndWhenExplicitlyTrue() {
		contextRunner.run(ctx -> assertThat(ctx).hasSingleBean(OutboxSchedulingConfig.class));

		contextRunner.withPropertyValues("circleup.email-outbox.worker-enabled=true")
				.run(ctx -> assertThat(ctx).hasSingleBean(OutboxSchedulingConfig.class));
	}

	@Test
	void schedulingConfigDisabledWhenWorkerDisabled() {
		contextRunner.withPropertyValues("circleup.email-outbox.worker-enabled=false")
				.run(ctx -> assertThat(ctx).doesNotHaveBean(OutboxSchedulingConfig.class));
	}
}
