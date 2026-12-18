package com.pestlain.review_service.application.dto;

import com.pestlain.review_service.application.ApplicationStatus;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record DecisionRequest(
        @NotNull
        ApplicationStatus status,
        String rejectReason

) {
}
