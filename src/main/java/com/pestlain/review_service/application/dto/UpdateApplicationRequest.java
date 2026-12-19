package com.pestlain.review_service.application.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record UpdateApplicationRequest(
        @NotNull
        @Min(1)
        @Digits(integer = 13, fraction = 2)
        BigDecimal amount,

        @Min(1)
        @NotNull
        Integer month,

        @NotBlank
        String text
) {
}
