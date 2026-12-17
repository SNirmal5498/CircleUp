package com.circleup.media.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class MinioPropertiesTest {

	@Autowired
	private MinioProperties boundProperties;

	@Test
	void bindsDefaultsFromTestConfigurationSafelyWithoutCredentials() {
		assertEquals("http://localhost:9000", boundProperties.getEndpoint());
		assertEquals("http://localhost:9000", boundProperties.resolvePublicEndpoint());
		assertEquals("circleup-media", boundProperties.getBucket());
		assertEquals("us-east-1", boundProperties.getRegion());
		assertEquals(Duration.ofMinutes(15), boundProperties.getDownloadUrlExpiry());
		assertFalse(boundProperties.isConfigured());
	}

	@Test
	void resolvePublicEndpointUsesPublicEndpointWhenConfiguredOtherwiseFallsBack() {
		MinioProperties props = new MinioProperties();
		props.setEndpoint("http://minio:9000");
		props.setPublicEndpoint("");
		assertEquals("http://minio:9000", props.resolvePublicEndpoint());

		props.setPublicEndpoint("https://media.circleup.local");
		assertEquals("https://media.circleup.local", props.resolvePublicEndpoint());
	}

	@Test
	void isConfiguredRequiresEndpointCredentialsAndBucket() {
		MinioProperties props = new MinioProperties();
		assertFalse(props.isConfigured());

		props.setAccessKey("test-access-key");
		assertFalse(props.isConfigured());

		props.setSecretKey("test-secret-key");
		assertTrue(props.isConfigured());

		props.setBucket("   ");
		assertFalse(props.isConfigured());
	}
}
