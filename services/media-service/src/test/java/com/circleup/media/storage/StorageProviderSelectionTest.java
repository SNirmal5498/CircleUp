package com.circleup.media.storage;

import com.circleup.media.config.MinioProperties;
import com.circleup.media.config.S3Properties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import static org.assertj.core.api.Assertions.assertThat;

class StorageProviderSelectionTest {

	@Configuration
	@EnableConfigurationProperties
	static class TestPropsConfig {
		@Bean
		MinioProperties minioProperties() {
			return new MinioProperties();
		}

		@Bean
		S3Properties s3Properties() {
			return new S3Properties();
		}
	}

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(
					TestPropsConfig.class,
					StorageProviderValidator.class,
					MinioClientProvider.class,
					MinioMediaStorageClient.class,
					S3ClientConfig.class,
					S3MediaStorageClient.class
			);

	@Test
	void selectsMinioWhenNoProviderIsConfigured() {
		contextRunner.run(context -> {
			assertThat(context).hasSingleBean(MediaStorageClient.class);
			assertThat(context).hasSingleBean(MinioMediaStorageClient.class);
			assertThat(context).hasSingleBean(MinioClientProvider.class);
			assertThat(context).doesNotHaveBean(S3MediaStorageClient.class);
			assertThat(context).doesNotHaveBean(S3Client.class);
			assertThat(context).doesNotHaveBean(S3Presigner.class);
		});
	}

	@Test
	void selectsOnlyMinioWhenProviderIsMinio() {
		contextRunner.withPropertyValues("circleup.storage.provider=minio").run(context -> {
			assertThat(context).hasSingleBean(MediaStorageClient.class);
			assertThat(context).hasSingleBean(MinioMediaStorageClient.class);
			assertThat(context).hasSingleBean(MinioClientProvider.class);
			assertThat(context).doesNotHaveBean(S3MediaStorageClient.class);
			assertThat(context).doesNotHaveBean(S3Client.class);
			assertThat(context).doesNotHaveBean(S3Presigner.class);
		});
	}

	@Test
	void selectsOnlyS3WhenProviderIsS3() {
		contextRunner.withPropertyValues(
				"circleup.storage.provider=s3",
				"circleup.s3.bucket=circleup-prod-media",
				"circleup.s3.region=us-east-1"
		).run(context -> {
			assertThat(context).hasSingleBean(MediaStorageClient.class);
			assertThat(context).hasSingleBean(S3MediaStorageClient.class);
			assertThat(context).hasSingleBean(S3Client.class);
			assertThat(context).hasSingleBean(S3Presigner.class);
			assertThat(context).doesNotHaveBean(MinioMediaStorageClient.class);
			assertThat(context).doesNotHaveBean(MinioClientProvider.class);
		});
	}

	@Test
	void failsStartupOnUnsupportedStorageProvider() {
		contextRunner.withPropertyValues("circleup.storage.provider=gcs").run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure())
					.hasStackTraceContaining("Unsupported STORAGE_PROVIDER")
					.hasStackTraceContaining("minio, s3");
		});
	}
}
