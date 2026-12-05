package org.application.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record EditInventoryRequest(
        @NotNull LocalDateTime updatedAt,
        @NotBlank @Size(max = 100) String unitNumber,
        @NotBlank @Size(max = 150) String labelCode,
        @NotNull @Positive Long itemId,
        @NotNull @Positive Long packagingTypeId,
        @Positive Long locationId,
        @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal grossWeight,
        @NotNull @PositiveOrZero @Digits(integer = 9, fraction = 3) BigDecimal tareWeight,
        @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal quantity,
        @NotNull @Positive Integer packageCount,
        @NotBlank @Size(max = 500) String reason
) {
}
