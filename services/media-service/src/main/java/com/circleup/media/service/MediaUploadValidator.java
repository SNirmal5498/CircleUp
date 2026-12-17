package com.circleup.media.service;

import com.circleup.media.config.MediaUploadProperties;
import com.circleup.media.config.MediaUploadProperties.MediaTypeUploadRule;
import com.circleup.media.entity.MediaType;
import com.circleup.media.security.ApiErrorResponse.ApiErrorDetail;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Validates media upload metadata against configurable MediaUploadProperties.
 */
@Component
public class MediaUploadValidator {

	private final MediaUploadProperties uploadProperties;

	public MediaUploadValidator(MediaUploadProperties uploadProperties) {
		this.uploadProperties = uploadProperties;
	}

	/**
	 * Normalizes a MIME content type (lowercase, stripping optional parameters such as charset).
	 */
	public String normalizeContentType(String contentType) {
		if (contentType == null) {
			return "";
		}
		int semicolonIndex = contentType.indexOf(';');
		String baseType = semicolonIndex >= 0 ? contentType.substring(0, semicolonIndex) : contentType;
		return baseType.trim().toLowerCase(Locale.ROOT);
	}

	/**
	 * Validates mediaType, contentType, and fileSizeBytes against configured rules.
	 */
	public String validateAndNormalize(MediaType mediaType, String contentType, Long fileSizeBytes) {
		if (mediaType == null) {
			throw new InvalidRequestException(
					"Request validation failed.",
					List.of(new ApiErrorDetail("mediaType", "mediaType is required"))
			);
		}
		if (fileSizeBytes == null || fileSizeBytes <= 0) {
			throw new InvalidRequestException(
					"Request validation failed.",
					List.of(new ApiErrorDetail("fileSizeBytes", "fileSizeBytes must be greater than 0"))
			);
		}

		MediaTypeUploadRule rule = mediaType == MediaType.IMAGE
				? uploadProperties.getImage()
				: uploadProperties.getVideo();

		if (rule == null || rule.getAllowedContentTypes() == null || rule.getAllowedContentTypes().isEmpty()
				|| rule.getMaxSizeBytes() <= 0) {
			throw new InvalidRequestException(
					"Uploads for media type " + mediaType + " are not enabled.",
					List.of(new ApiErrorDetail("mediaType", mediaType + " upload rules are not configured"))
			);
		}

		String normalizedType = normalizeContentType(contentType);
		boolean allowed = rule.getAllowedContentTypes().stream()
				.map(this::normalizeContentType)
				.anyMatch(configured -> !configured.isEmpty() && configured.equals(normalizedType));

		if (!allowed) {
			throw new InvalidRequestException(
					"Unsupported content type for " + mediaType + ".",
					List.of(new ApiErrorDetail("contentType", "Unsupported contentType for " + mediaType))
			);
		}

		if (fileSizeBytes > rule.getMaxSizeBytes()) {
			throw new InvalidRequestException(
					"File size exceeds the maximum allowed limit for " + mediaType + ".",
					List.of(new ApiErrorDetail("fileSizeBytes",
							"fileSizeBytes must not exceed " + rule.getMaxSizeBytes() + " bytes"))
			);
		}

		return normalizedType;
	}
}
