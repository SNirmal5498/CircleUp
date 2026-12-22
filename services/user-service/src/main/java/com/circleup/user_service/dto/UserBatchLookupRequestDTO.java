package com.circleup.user_service.dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for batch user profile lookup ({@code POST /api/users/batch}).
 */
public record UserBatchLookupRequestDTO(
        @NotNull(message = "userIds is required")
        @Size(max = 100, message = "A maximum of 100 userIds may be requested at once")
        List<String> userIds
) {
}
