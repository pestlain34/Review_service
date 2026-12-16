package com.pestlain.review_service.auth.dto;

import com.pestlain.review_service.auth.user.UserStatus;

import java.util.UUID;

public record UserResponse(
        UUID id,
        String username,
        UserStatus status
) {
}
