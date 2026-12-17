package com.circleup.media.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Spring-style paginated API response envelope (content, page, size, totalElements, totalPages).
 */
public record PageResponse<T>(
		List<T> content,
		int page,
		int size,
		long totalElements,
		int totalPages
) {
	public static <T> PageResponse<T> from(Page<T> pageData) {
		return new PageResponse<>(
				pageData.getContent(),
				pageData.getNumber(),
				pageData.getSize(),
				pageData.getTotalElements(),
				pageData.getTotalPages()
		);
	}
}
