package org.application.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record ReceiveInventoryRequest(

        @NotNull(message = "Warehouse is required")
        @Positive(message = "Invalid warehouse ID")
        Long warehouseId,

        @NotNull(message = "Location is required")
        @Positive(message = "Invalid location ID")
        Long locationId,

        @NotNull(message = "Product is required")
        @Positive(message = "Invalid product ID")
        Long itemId,

        @NotNull(message = "Packaging type is required")
        @Positive(message = "Invalid packaging type ID")
        Long packagingTypeId,

        @NotBlank(message = "Pallet number is required")
        @Size(
                max = 100,
                message = "Pallet number cannot exceed 100 characters"
        )
        String palletNumber,

        @NotBlank(message = "Label code is required")
        @Size(
                max = 150,
                message = "Label code cannot exceed 150 characters"
        )
        String labelCode,

        @NotNull(message = "Gross weight is required")
        @Positive(message = "Gross weight must be greater than zero")
        @Digits(
                integer = 9,
                fraction = 3,
                message = "Gross weight exceeds supported precision"
        )
        BigDecimal grossWeight,

        @NotNull(message = "Tare weight is required")
        @PositiveOrZero(message = "Tare weight cannot be negative")
        @Digits(
                integer = 9,
                fraction = 3,
                message = "Tare weight exceeds supported precision"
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
                message = "Quantity exceeds supported precision"
        )
        BigDecimal quantity,

        @Size(
                max = 100,
                message = "Reference number cannot exceed 100 characters"
        )
        String referenceNumber,

        @Size(
                max = 500,
                message = "Notes cannot exceed 500 characters"
        )
        String notes

) {

        @AssertTrue(message = "Gross weight must be greater than tare weight")
        public boolean isWeightValid() {

                if (grossWeight == null || tareWeight == null) {
                        return true;
                }

                return grossWeight.compareTo(tareWeight) > 0;
        }
}