package com.pestlain.review_service.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.*;

public record CreateApplicationRequest(

    @Min(1)
    @NotNull
    BigDecimal amount,

    @Min(1)
    @NotNull
    Integer month,

    @NotBlank
    String text,

    @NotNull
    UUID userId

) {
}
