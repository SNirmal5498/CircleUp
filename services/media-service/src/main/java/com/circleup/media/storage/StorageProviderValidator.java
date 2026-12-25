package com.circleup.media.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Fails fast at startup if {@code circleup.storage.provider} is set to an unsupported value.
 */
@Component
public class StorageProviderValidator {

	private static final Set<String> SUPPORTED_PROVIDERS = Set.of("minio", "s3");

	public StorageProviderValidator(@Value("${circleup.storage.provider:minio}") String provider) {
		String normalized = provider == null ? "" : provider.trim().toLowerCase();
		if (!SUPPORTED_PROVIDERS.contains(normalized)) {
			throw new IllegalStateException(
					"Unsupported STORAGE_PROVIDER '" + provider + "'. Allowed values are: minio, s3."
			);
		}
	}
}
