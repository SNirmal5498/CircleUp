package com.circleup.media.service;

import com.circleup.media.storage.MediaStorageClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvatarServiceTest {

	private MediaStorageClient storageClient;
	private AvatarService avatarService;

	@BeforeEach
	void setUp() {
		storageClient = Mockito.mock(MediaStorageClient.class);
		avatarService = new AvatarService(storageClient, 5L * 1024 * 1024);
	}

	private byte[] samplePng(int width, int height) throws Exception {
		BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(Color.BLUE);
		g.fillRect(0, 0, width, height);
		g.dispose();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "png", out);
		return out.toByteArray();
	}

	@Test
	void uploadsResized512x512PngWithRandomKey() throws Exception {
		byte[] input = samplePng(800, 600);

		AvatarService.AvatarUploadResult result = avatarService.uploadAvatar(input);

		assertThat(result.avatarUrl()).matches("^/api/media/avatars/[0-9a-f-]{36}\\.png$");
		assertThat(result.avatarUrl().length()).isLessThanOrEqualTo(255);
		assertThat(result.contentType()).isEqualTo("image/png");

		ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
		ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
		verify(storageClient).putObject(keyCaptor.capture(), bytesCaptor.capture(), eq("image/png"));
		assertThat(keyCaptor.getValue()).startsWith("avatars/").endsWith(".png");

		BufferedImage stored = ImageIO.read(new ByteArrayInputStream(bytesCaptor.getValue()));
		assertThat(stored.getWidth()).isEqualTo(512);
		assertThat(stored.getHeight()).isEqualTo(512);
	}

	@Test
	void rejectsFakeExtensionAndOversizedFiles() {
		byte[] fakeTextAsJpg = "not an image file at all".getBytes();
		assertThatThrownBy(() -> avatarService.uploadAvatar(fakeTextAsJpg))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("JPG, PNG, and WebP");

		AvatarService tinyLimitService = new AvatarService(storageClient, 100);
		byte[] largerBytes = new byte[200];
		assertThatThrownBy(() -> tinyLimitService.uploadAvatar(largerBytes))
				.isInstanceOf(AvatarService.AvatarPayloadTooLargeException.class);
	}

	@Test
	void rejectsPathTraversalWhenReadingAvatar() {
		assertThat(avatarService.getAvatarBytes("../secrets.png")).isEmpty();
		when(storageClient.getObjectBytes("avatars/11111111-1111-4111-8111-111111111111.png"))
				.thenReturn(Optional.of(new byte[]{1, 2, 3}));
		assertThat(avatarService.getAvatarBytes("11111111-1111-4111-8111-111111111111.png"))
				.isPresent();
	}
}
