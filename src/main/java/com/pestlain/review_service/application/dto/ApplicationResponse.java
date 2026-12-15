package com.pestlain.review_service.application.dto;

import com.pestlain.review_service.application.ApplicationStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ApplicationResponse(
    UUID id,
    String text,
    BigDecimal amount,
    Integer month,
    ApplicationStatus status,
    String rejectReason,
    Instant createdAt,
    UUID userId,
    UUID decidedBy
) {
}
