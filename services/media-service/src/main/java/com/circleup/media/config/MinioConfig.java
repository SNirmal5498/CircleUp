package com.circleup.media.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Enables MinIO configuration properties binding without eagerly connecting or creating buckets at startup.
 */
@Configuration
@EnableConfigurationProperties({
		MinioProperties.class,
		MediaUploadProperties.class,
		MediaUploadCleanupProperties.class
})
public class MinioConfig {
}
