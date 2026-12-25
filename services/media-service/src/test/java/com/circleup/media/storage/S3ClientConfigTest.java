package com.circleup.media.storage;

import com.circleup.media.config.S3Properties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class S3ClientConfigTest {

	@Configuration
	@EnableConfigurationProperties
	static class TestS3PropsConfig {
		@Bean
		S3Properties s3Properties() {
			return new S3Properties();
		}
	}

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(TestS3PropsConfig.class, S3ClientConfig.class);

	@Test
	void doesNotCreateS3BeansWhenProviderIsDefaultOrMinio() {
		contextRunner.run(context -> {
			assertThat(context).doesNotHaveBean(S3ClientConfig.class);
			assertThat(context).doesNotHaveBean(S3Client.class);
			assertThat(context).doesNotHaveBean(S3Presigner.class);
		});

		contextRunner.withPropertyValues("circleup.storage.provider=minio").run(context -> {
			assertThat(context).doesNotHaveBean(S3ClientConfig.class);
			assertThat(context).doesNotHaveBean(S3Client.class);
			assertThat(context).doesNotHaveBean(S3Presigner.class);
		});
	}

	@Test
	void createsS3ClientAndPresignerWithVirtualHostedStyleInProduction() {
		contextRunner.withPropertyValues(
				"circleup.storage.provider=s3",
				"circleup.s3.bucket=circleup-prod-media",
				"circleup.s3.region=us-west-2"
		).run(context -> {
			assertThat(context).hasSingleBean(S3Client.class);
			assertThat(context).hasSingleBean(S3Presigner.class);

			S3Client client = context.getBean(S3Client.class);
			assertEquals(Region.US_WEST_2, client.serviceClientConfiguration().region());
			assertThat(client.serviceClientConfiguration().endpointOverride()).isEmpty();
			assertFalse(S3ClientConfig.buildServiceConfiguration(context.getBean(S3Properties.class)).pathStyleAccessEnabled());
		});
	}

	@Test
	void configuresEndpointOverrideAndPathStyleAccessForCustomEndpoint() {
		contextRunner.withPropertyValues(
				"circleup.storage.provider=s3",
				"circleup.s3.bucket=circleup-local-s3",
				"circleup.s3.region=us-east-1",
				"circleup.s3.endpoint=http://localhost:4566"
		).run(context -> {
			assertThat(context).hasSingleBean(S3Client.class);
			assertThat(context).hasSingleBean(S3Presigner.class);

			S3Client client = context.getBean(S3Client.class);
			assertThat(client.serviceClientConfiguration().endpointOverride())
					.contains(URI.create("http://localhost:4566"));
			assertTrue(S3ClientConfig.buildServiceConfiguration(context.getBean(S3Properties.class)).pathStyleAccessEnabled());
		});
	}

	@Test
	void failsStartupWhenS3ProviderSelectedWithMissingBucketOrInvalidEndpoint() {
		contextRunner.withPropertyValues(
				"circleup.storage.provider=s3",
				"circleup.s3.bucket=",
				"circleup.s3.region=us-east-1"
		).run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasStackTraceContaining("S3_BUCKET");
		});

		contextRunner.withPropertyValues(
				"circleup.storage.provider=s3",
				"circleup.s3.bucket=my-bucket",
				"circleup.s3.region=us-east-1",
				"circleup.s3.endpoint=not-a-url"
		).run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasStackTraceContaining("circleup.s3.endpoint");
		});
	}
}
