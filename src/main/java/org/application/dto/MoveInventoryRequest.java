package org.application.dto;

import jakarta.validation.constraints.*;

public record MoveInventoryRequest(

        @NotNull(message = "Inventory unit is required")
        @Positive(message = "Invalid inventory unit ID")
        Long inventoryUnitId,

        @NotNull(message = "Destination location is required")
        @Positive(message = "Invalid destination location ID")
        Long destinationLocationId,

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
}