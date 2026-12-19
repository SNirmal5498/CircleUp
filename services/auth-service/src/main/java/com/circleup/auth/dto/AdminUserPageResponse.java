package com.circleup.auth.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Paginated response payload for administrative user listings.
 */
public record AdminUserPageResponse(
		List<AdminUserResponse> items,
		int page,
		int size,
		long totalElements,
		int totalPages,
		boolean hasNext,
		boolean hasPrevious
) {
	public static AdminUserPageResponse from(Page<AdminUserResponse> page) {
		return new AdminUserPageResponse(
				page.getContent(),
				page.getNumber(),
				page.getSize(),
				page.getTotalElements(),
				page.getTotalPages(),
				page.hasNext(),
				page.hasPrevious()
		);
	}
}
