package com.circleup.media.storage;

import com.circleup.media.config.MinioProperties;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.errors.ErrorResponseException;
import io.minio.messages.ErrorResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MinioMediaStorageClientTest {

	@Mock
	private MinioClientProvider clientProvider;

	@Mock
	private MinioClient internalClient;

	@Mock
	private MinioClient publicClient;

	private MinioProperties properties;
	private MinioMediaStorageClient storageClient;

	@BeforeEach
	void setUp() {
		properties = new MinioProperties();
		properties.setEndpoint("http://minio:9000");
		properties.setPublicEndpoint("https://cdn.circleup.local");
		properties.setAccessKey("test-access-key");
		properties.setSecretKey("test-secret-key");
		properties.setBucket("circleup-media");
		properties.setRegion("us-east-1");

		storageClient = new MinioMediaStorageClient(properties, clientProvider);
	}

	@Test
	void generatesPresignedPutUrlUsingPublicClient() throws Exception {
		when(clientProvider.getPublicClient()).thenReturn(publicClient);
		when(publicClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
				.thenReturn("https://cdn.circleup.local/circleup-media/groups/1/photo.jpg?X-Amz-Signature=abc");

		PresignedUploadUrl result = storageClient.generatePresignedPutUrl(
				"groups/1/photo.jpg",
				"image/jpeg",
				Duration.ofMinutes(10)
		);

		assertEquals("https://cdn.circleup.local/circleup-media/groups/1/photo.jpg?X-Amz-Signature=abc", result.url());
		assertEquals("circleup-media", result.bucket());
		assertEquals("groups/1/photo.jpg", result.objectKey());
		assertNotNull(result.expiresAt());
		verify(clientProvider, never()).getInternalClient();
	}

	@Test
	void retrievesObjectMetadataAndExistsUsingInternalClient() throws Exception {
		StatObjectResponse stat = mock(StatObjectResponse.class);
		when(stat.size()).thenReturn(4096L);
		when(stat.contentType()).thenReturn("image/png");
		when(clientProvider.getInternalClient()).thenReturn(internalClient);
		when(internalClient.statObject(any(StatObjectArgs.class))).thenReturn(stat);

		Optional<StoredObjectMetadata> metadata = storageClient.getObjectMetadata("groups/1/image.png");

		assertTrue(metadata.isPresent());
		assertEquals("circleup-media", metadata.get().bucket());
		assertEquals("groups/1/image.png", metadata.get().objectKey());
		assertEquals(4096L, metadata.get().sizeBytes());
		assertEquals("image/png", metadata.get().contentType());
		assertTrue(storageClient.objectExists("groups/1/image.png"));
		verify(clientProvider, never()).getPublicClient();
	}

	@Test
	void returnsEmptyWhenObjectDoesNotExist() throws Exception {
		ErrorResponse errorResponse = mock(ErrorResponse.class);
		when(errorResponse.code()).thenReturn("NoSuchKey");
		ErrorResponseException notFound = mock(ErrorResponseException.class);
		when(notFound.errorResponse()).thenReturn(errorResponse);

		when(clientProvider.getInternalClient()).thenReturn(internalClient);
		when(internalClient.statObject(any(StatObjectArgs.class))).thenThrow(notFound);

		assertTrue(storageClient.getObjectMetadata("groups/1/missing.jpg").isEmpty());
		assertFalse(storageClient.objectExists("groups/1/missing.jpg"));
	}

	@Test
	void deletesObjectUsingInternalClient() throws Exception {
		when(clientProvider.getInternalClient()).thenReturn(internalClient);

		storageClient.deleteObject("groups/1/photo.jpg");

		verify(internalClient).removeObject(any(RemoveObjectArgs.class));
		verify(clientProvider, never()).getPublicClient();
	}

	@Test
	void throwsStorageUnavailableWhenConfigurationIsMissing() {
		properties.setAccessKey("");
		properties.setSecretKey("");

		assertThrows(MediaStorageUnavailableException.class,
				() -> storageClient.generatePresignedPutUrl("groups/1/photo.jpg", "image/jpeg", Duration.ofMinutes(5)));
		assertThrows(MediaStorageUnavailableException.class,
				() -> storageClient.objectExists("groups/1/photo.jpg"));
		assertThrows(MediaStorageUnavailableException.class,
				() -> storageClient.getObjectMetadata("groups/1/photo.jpg"));
		assertThrows(MediaStorageUnavailableException.class,
				() -> storageClient.deleteObject("groups/1/photo.jpg"));
	}

	@Test
	void throwsStorageUnavailableOnConnectionFailure() throws Exception {
		when(clientProvider.getPublicClient()).thenReturn(publicClient);
		when(publicClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
				.thenThrow(new IOException("Connection refused"));

		when(clientProvider.getInternalClient()).thenReturn(internalClient);
		when(internalClient.statObject(any(StatObjectArgs.class)))
				.thenThrow(new IOException("Connection refused"));
		doThrow(new IOException("Connection refused"))
				.when(internalClient).removeObject(any(RemoveObjectArgs.class));

		assertThrows(MediaStorageUnavailableException.class,
				() -> storageClient.generatePresignedPutUrl("groups/1/photo.jpg", "image/jpeg", Duration.ofMinutes(5)));
		assertThrows(MediaStorageUnavailableException.class,
				() -> storageClient.getObjectMetadata("groups/1/photo.jpg"));
		assertThrows(MediaStorageUnavailableException.class,
				() -> storageClient.deleteObject("groups/1/photo.jpg"));
	}
}
