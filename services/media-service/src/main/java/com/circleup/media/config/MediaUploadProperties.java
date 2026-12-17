package com.circleup.media.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Configurable file validation rules for media uploads.
 */
@ConfigurationProperties(prefix = "circleup.media.upload")
public class MediaUploadProperties {

	private MediaTypeUploadRule image = new MediaTypeUploadRule(
			List.of("image/jpeg", "image/png", "image/webp"),
			10L * 1024 * 1024
	);

	private MediaTypeUploadRule video = new MediaTypeUploadRule(
			List.of(),
			0L
	);

	public MediaTypeUploadRule getImage() {
		return image;
	}

	public void setImage(MediaTypeUploadRule image) {
		this.image = image;
	}

	public MediaTypeUploadRule getVideo() {
		return video;
	}

	public void setVideo(MediaTypeUploadRule video) {
		this.video = video;
	}

	public static class MediaTypeUploadRule {

		private List<String> allowedContentTypes = new ArrayList<>();
		private long maxSizeBytes;

		public MediaTypeUploadRule() {
		}

		public MediaTypeUploadRule(List<String> allowedContentTypes, long maxSizeBytes) {
			this.allowedContentTypes = new ArrayList<>(allowedContentTypes);
			this.maxSizeBytes = maxSizeBytes;
		}

		public List<String> getAllowedContentTypes() {
			return allowedContentTypes;
		}

		public void setAllowedContentTypes(List<String> allowedContentTypes) {
			this.allowedContentTypes = allowedContentTypes == null
					? new ArrayList<>()
					: new ArrayList<>(allowedContentTypes);
		}

		public long getMaxSizeBytes() {
			return maxSizeBytes;
		}

		public void setMaxSizeBytes(long maxSizeBytes) {
			this.maxSizeBytes = maxSizeBytes;
		}
	}
}
