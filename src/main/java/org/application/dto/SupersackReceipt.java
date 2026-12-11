package org.application.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record SupersackReceipt(
        @NotNull @Positive Long warehouseId,
        @NotNull @Positive Long itemId,
        @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal grossWeight,
        @NotNull @Min(1) @Max(5) Integer packageCount,
        @NotBlank @Pattern(regexp = "CLO|MLO") String prefix
) {}
