package com.circleup.media.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Standard paginated API response envelope aligned with frontend PaginatedResponse.
 */
public record PagedResponse<T>(
		List<T> items,
		int page,
		int size,
		long totalItems,
		int totalPages
) {
	public static <T> PagedResponse<T> from(Page<T> pageData) {
		return new PagedResponse<>(
				pageData.getContent(),
				pageData.getNumber(),
				pageData.getSize(),
				pageData.getTotalElements(),
				pageData.getTotalPages()
		);
	}
}
