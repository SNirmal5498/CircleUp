package com.circleup.expense.testsupport;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ContextConfigurationAttributes;
import org.springframework.test.context.ContextCustomizer;
import org.springframework.test.context.ContextCustomizerFactory;
import org.springframework.test.context.MergedContextConfiguration;

import java.util.List;

/**
 * Automatically starts embedded Redis and binds spring.data.redis.host/port for Spring Boot tests
 * unless {@code circleup.test.redis.embedded=false} is set.
 */
public class EmbeddedRedisTestContextCustomizerFactory implements ContextCustomizerFactory {

	@Override
	public ContextCustomizer createContextCustomizer(
			Class<?> testClass,
			List<ContextConfigurationAttributes> configAttributes
	) {
		return new EmbeddedRedisContextCustomizer();
	}

	private static final class EmbeddedRedisContextCustomizer implements ContextCustomizer {

		@Override
		public void customizeContext(
				ConfigurableApplicationContext context,
				MergedContextConfiguration mergedConfig
		) {
			String embeddedFlag = context.getEnvironment().getProperty("circleup.test.redis.embedded", "true");
			if ("false".equalsIgnoreCase(embeddedFlag)) {
				return;
			}
			int port = EmbeddedRedisHolder.ensureStarted();
			TestPropertyValues.of(
					"spring.data.redis.host=127.0.0.1",
					"spring.data.redis.port=" + port
			).applyTo(context);
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof EmbeddedRedisContextCustomizer;
		}

		@Override
		public int hashCode() {
			return EmbeddedRedisContextCustomizer.class.hashCode();
		}
	}
}
