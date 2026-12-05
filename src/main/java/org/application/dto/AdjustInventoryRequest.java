package org.application.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record AdjustInventoryRequest(

        @NotNull(message = "Inventory unit is required")
        @Positive(message = "Invalid inventory unit ID")
        Long inventoryUnitId,

        @NotNull(message = "Gross weight is required")
        @Positive(message = "Gross weight must be greater than zero")
        @Digits(
                integer = 9,
                fraction = 3,
                message = "Invalid gross weight precision"
        )
        BigDecimal grossWeight,

        @NotNull(message = "Tare weight is required")
        @PositiveOrZero(message = "Tare weight cannot be negative")
        @Digits(
                integer = 9,
                fraction = 3,
                message = "Invalid tare weight precision"
        )
        BigDecimal tareWeight,

        @NotNull(message = "Package count is required")
        @Positive(message = "Package count must be greater than zero")
        Integer packageCount,

        @NotNull(message = "Quantity is required")
        @Positive(message = "Quantity must be greater than zero")
        @Digits(
                integer = 9,
                fraction = 3,
                message = "Invalid quantity precision"
        )
        BigDecimal quantity,

        @Size(
                max = 100,
                message = "Reference number cannot exceed 100 characters"
        )
        String referenceNumber,

        @NotBlank(message = "An adjustment reason is required")
        @Size(
                max = 500,
                message = "Adjustment reason cannot exceed 500 characters"
        )
        String reason

) {

    @AssertTrue(
            message = "Gross weight must be greater than tare weight"
    )
    public boolean isWeightValid() {

        if (grossWeight == null || tareWeight == null) {
            return true;
        }

        return grossWeight.compareTo(tareWeight) > 0;
    }
}