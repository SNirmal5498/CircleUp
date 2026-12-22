package com.circleup.media.service;

import com.circleup.media.storage.MediaStorageClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Handles profile avatar validation, EXIF-stripping 512x512 resizing,
 * and storage in the shared MinIO bucket under {@code avatars/<uuid>.png}.
 */
@Service
public class AvatarService {

	public static final int AVATAR_SIZE = 512;
	private static final String AVATAR_PREFIX = "avatars/";
	private static final String OUTPUT_CONTENT_TYPE = "image/png";
	private static final Pattern SAFE_FILENAME = Pattern.compile(
			"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.png$"
	);

	private final MediaStorageClient storageClient;
	private final long maxSizeBytes;

	public AvatarService(
			MediaStorageClient storageClient,
			@Value("${circleup.media.avatar.max-size-bytes:5242880}") long maxSizeBytes
	) {
		this.storageClient = storageClient;
		this.maxSizeBytes = maxSizeBytes;
	}

	public long getMaxSizeBytes() {
		return maxSizeBytes;
	}

	public AvatarUploadResult uploadAvatar(byte[] rawBytes) {
		if (rawBytes == null || rawBytes.length == 0) {
			throw new IllegalArgumentException("Please select an image file to upload.");
		}
		if (rawBytes.length > maxSizeBytes) {
			long maxMb = Math.max(1L, Math.round(maxSizeBytes / (1024.0 * 1024.0)));
			throw new AvatarPayloadTooLargeException(
					"Profile image must be " + maxMb + " MB or smaller."
			);
		}
		if (!hasAllowedMagicBytes(rawBytes)) {
			throw new IllegalArgumentException(
					"Only JPG, PNG, and WebP image files are allowed."
			);
		}

		BufferedImage decoded = decodeImage(rawBytes);
		if (decoded == null) {
			throw new IllegalArgumentException(
					"Unable to process this image. Please upload a valid JPG, PNG, or WebP file."
			);
		}

		byte[] processedPng = resizeCenterCropToPng(decoded);
		String filename = UUID.randomUUID() + ".png";
		String objectKey = AVATAR_PREFIX + filename;

		storageClient.putObject(objectKey, processedPng, OUTPUT_CONTENT_TYPE);
		return new AvatarUploadResult("/api/media/avatars/" + filename, OUTPUT_CONTENT_TYPE, processedPng.length);
	}

	public Optional<byte[]> getAvatarBytes(String filename) {
		if (filename == null || !SAFE_FILENAME.matcher(filename).matches()) {
			return Optional.empty();
		}
		return storageClient.getObjectBytes(AVATAR_PREFIX + filename);
	}

	private BufferedImage decodeImage(byte[] rawBytes) {
		try (ByteArrayInputStream in = new ByteArrayInputStream(rawBytes)) {
			return ImageIO.read(in);
		} catch (IOException ex) {
			throw new IllegalArgumentException(
					"Unable to read the uploaded image file.", ex
			);
		}
	}

	/**
	 * Center-crops and scales to 512x512 into a fresh RGB BufferedImage.
	 * Re-encoding to PNG drops all source EXIF/GPS/XMP metadata completely.
	 */
	private byte[] resizeCenterCropToPng(BufferedImage source) {
		int srcW = source.getWidth();
		int srcH = source.getHeight();
		int square = Math.min(srcW, srcH);
		int cropX = (srcW - square) / 2;
		int cropY = (srcH - square) / 2;

		BufferedImage output = new BufferedImage(AVATAR_SIZE, AVATAR_SIZE, BufferedImage.TYPE_INT_RGB);
		Graphics2D g2d = output.createGraphics();
		try {
			g2d.setColor(Color.WHITE);
			g2d.fillRect(0, 0, AVATAR_SIZE, AVATAR_SIZE);
			g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2d.drawImage(
					source,
					0, 0, AVATAR_SIZE, AVATAR_SIZE,
					cropX, cropY, cropX + square, cropY + square,
					null
			);
		} finally {
			g2d.dispose();
		}

		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			if (!ImageIO.write(output, "png", out)) {
				throw new IllegalStateException("PNG image writer is unavailable.");
			}
			return out.toByteArray();
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to encode resized avatar image.", ex);
		}
	}

	static boolean hasAllowedMagicBytes(byte[] bytes) {
		if (bytes.length < 12) {
			return false;
		}
		// JPEG: FF D8 FF
		boolean isJpeg = (bytes[0] & 0xFF) == 0xFF
				&& (bytes[1] & 0xFF) == 0xD8
				&& (bytes[2] & 0xFF) == 0xFF;
		if (isJpeg) {
			return true;
		}
		// PNG: 89 50 4E 47 0D 0A 1A 0A
		boolean isPng = (bytes[0] & 0xFF) == 0x89
				&& (bytes[1] & 0xFF) == 0x50
				&& (bytes[2] & 0xFF) == 0x4E
				&& (bytes[3] & 0xFF) == 0x47
				&& (bytes[4] & 0xFF) == 0x0D
				&& (bytes[5] & 0xFF) == 0x0A
				&& (bytes[6] & 0xFF) == 0x1A
				&& (bytes[7] & 0xFF) == 0x0A;
		if (isPng) {
			return true;
		}
		// WebP: "RIFF" .... "WEBP"
		return bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
				&& bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
	}

	public record AvatarUploadResult(String avatarUrl, String contentType, long sizeBytes) {
	}

	public static class AvatarPayloadTooLargeException extends RuntimeException {
		public AvatarPayloadTooLargeException(String message) {
			super(message);
		}
	}
}
