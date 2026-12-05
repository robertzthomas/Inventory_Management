package org.application.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record BulkInventoryRequest(
        @NotNull Action action,
        @NotNull @Size(min = 1, max = 100) List<@NotNull @Positive Long> inventoryUnitIds,
        @Positive Long destinationLocationId,
        @Size(max = 100) String referenceNumber,
        @Size(max = 500) String notes
) {
    public enum Action { MOVE, SHIP }
}
