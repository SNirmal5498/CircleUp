package com.circleup.media.storage;

import com.circleup.media.config.S3Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class S3MediaStorageClientTest {

	private static final String BUCKET = "circleup-test-s3";
	private static final String KEY = "groups/g1/media/photo.png";

	private S3Client s3Client;
	private S3Presigner s3Presigner;
	private S3Properties s3Properties;
	private S3MediaStorageClient client;

	@BeforeEach
	void setUp() {
		s3Client = mock(S3Client.class);
		s3Presigner = mock(S3Presigner.class);
		s3Properties = new S3Properties();
		s3Properties.setBucket(BUCKET);
		s3Properties.setRegion("us-east-1");
		s3Properties.setPresignedUrlExpiry(Duration.ofMinutes(10));
		s3Properties.setDownloadUrlExpiry(Duration.ofMinutes(5));
		client = new S3MediaStorageClient(s3Client, s3Presigner, s3Properties);
	}

	@Test
	void generatesPresignedPutUrlWithContentTypeAndConfiguredExpiry() throws Exception {
		Instant expiresAt = Instant.now().plus(Duration.ofMinutes(10));
		PresignedPutObjectRequest presigned = mock(PresignedPutObjectRequest.class);
		when(presigned.url()).thenReturn(URI.create("https://circleup-test-s3.s3.amazonaws.com/put").toURL());
		when(presigned.expiration()).thenReturn(expiresAt);
		when(s3Presigner.presignPutObject(any(PutObjectPresignRequest.class))).thenReturn(presigned);

		PresignedUploadUrl result = client.generatePresignedPutUrl(KEY, "image/png", null);

		assertEquals("https://circleup-test-s3.s3.amazonaws.com/put", result.url());
		assertEquals(BUCKET, result.bucket());
		assertEquals(KEY, result.objectKey());
		assertEquals(expiresAt, result.expiresAt());

		ArgumentCaptor<PutObjectPresignRequest> captor = ArgumentCaptor.forClass(PutObjectPresignRequest.class);
		verify(s3Presigner).presignPutObject(captor.capture());
		assertEquals(Duration.ofMinutes(10), captor.getValue().signatureDuration());
		assertEquals("image/png", captor.getValue().putObjectRequest().contentType());
		assertEquals(BUCKET, captor.getValue().putObjectRequest().bucket());
		assertEquals(KEY, captor.getValue().putObjectRequest().key());
	}

	@Test
	void generatesPresignedGetUrlWithConfiguredExpiry() throws Exception {
		Instant expiresAt = Instant.now().plus(Duration.ofMinutes(5));
		PresignedGetObjectRequest presigned = mock(PresignedGetObjectRequest.class);
		when(presigned.url()).thenReturn(URI.create("https://circleup-test-s3.s3.amazonaws.com/get").toURL());
		when(presigned.expiration()).thenReturn(expiresAt);
		when(s3Presigner.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(presigned);

		PresignedDownloadUrl result = client.generatePresignedGetUrl(KEY, null);

		assertEquals("https://circleup-test-s3.s3.amazonaws.com/get", result.url());
		assertEquals(expiresAt, result.expiresAt());

		ArgumentCaptor<GetObjectPresignRequest> captor = ArgumentCaptor.forClass(GetObjectPresignRequest.class);
		verify(s3Presigner).presignGetObject(captor.capture());
		assertEquals(Duration.ofMinutes(5), captor.getValue().signatureDuration());
		assertEquals(BUCKET, captor.getValue().getObjectRequest().bucket());
		assertEquals(KEY, captor.getValue().getObjectRequest().key());
	}

	@Test
	void handlesObjectExistsAndMetadataIncludingNotFoundAndErrors() {
		when(s3Client.headObject(any(HeadObjectRequest.class))).thenReturn(
				HeadObjectResponse.builder().contentLength(2048L).contentType("image/png").build()
		);
		assertTrue(client.objectExists(KEY));
		StoredObjectMetadata metadata = client.getObjectMetadata(KEY).orElseThrow();
		assertEquals(2048L, metadata.sizeBytes());
		assertEquals("image/png", metadata.contentType());

		when(s3Client.headObject(any(HeadObjectRequest.class))).thenThrow(NoSuchKeyException.builder().build());
		assertFalse(client.objectExists(KEY));
		assertTrue(client.getObjectMetadata(KEY).isEmpty());

		when(s3Client.headObject(any(HeadObjectRequest.class)))
				.thenThrow(S3Exception.builder().statusCode(404).message("Not Found").build());
		assertTrue(client.getObjectMetadata(KEY).isEmpty());

		when(s3Client.headObject(any(HeadObjectRequest.class)))
				.thenThrow(S3Exception.builder().statusCode(500).message("Internal Error").build());
		assertThrows(MediaStorageUnavailableException.class, () -> client.getObjectMetadata(KEY));
	}

	@Test
	void uploadsReadsAndDeletesObjectsAndMapsErrors() {
		byte[] bytes = new byte[]{1, 2, 3, 4};
		client.putObject(KEY, bytes, "image/png");
		ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
		verify(s3Client).putObject(putCaptor.capture(), any(RequestBody.class));
		assertEquals(BUCKET, putCaptor.getValue().bucket());
		assertEquals(KEY, putCaptor.getValue().key());
		assertEquals("image/png", putCaptor.getValue().contentType());

		when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
				.thenReturn(ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), bytes));
		Optional<byte[]> loaded = client.getObjectBytes(KEY);
		assertTrue(loaded.isPresent());
		assertArrayEquals(bytes, loaded.get());

		when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
				.thenThrow(NoSuchKeyException.builder().build());
		assertTrue(client.getObjectBytes(KEY).isEmpty());

		when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
				.thenThrow(SdkClientException.create("network down"));
		assertThrows(MediaStorageUnavailableException.class, () -> client.getObjectBytes(KEY));

		client.deleteObject(KEY);
		ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
		verify(s3Client).deleteObject(deleteCaptor.capture());
		assertEquals(BUCKET, deleteCaptor.getValue().bucket());
		assertEquals(KEY, deleteCaptor.getValue().key());
	}

	@Test
	void rejectsInvalidObjectKeys() {
		assertThrows(NullPointerException.class, () -> client.deleteObject(null));
		assertThrows(IllegalArgumentException.class, () -> client.deleteObject("   "));
		assertThrows(IllegalArgumentException.class, () -> client.deleteObject("../secret.txt"));
		assertThrows(IllegalArgumentException.class, () -> client.deleteObject("/leading/slash.png"));
	}
}
