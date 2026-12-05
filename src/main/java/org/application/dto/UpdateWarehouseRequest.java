package org.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateWarehouseRequest(

        @NotBlank(message = "Warehouse name is required")
        @Size(
                max = 100,
                message = "Warehouse name cannot exceed 100 characters"
        )
        String name,

        @NotBlank(message = "Warehouse code is required")
        @Size(
                max = 50,
                message = "Warehouse code cannot exceed 50 characters"
        )
        String code,

        @Size(max = 255)
        String addressLine1,

        @Size(max = 255)
        String addressLine2,

        @Size(max = 100)
        String city,

        @Size(max = 100)
        String state,

        @Size(max = 20)
        String postalCode,

        @Size(max = 100)
        String country,

        @Size(max = 64)
        String timeZone

) {
}