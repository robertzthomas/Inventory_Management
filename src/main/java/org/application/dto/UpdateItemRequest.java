package org.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateItemRequest(

        @NotBlank(message = "SKU is required")
        @Size(
                max = 100,
                message = "SKU cannot exceed 100 characters"
        )
        String sku,

        @NotBlank(message = "Product name is required")
        @Size(
                max = 150,
                message = "Product name cannot exceed 150 characters"
        )
        String name,

        @Size(
                max = 500,
                message = "Description cannot exceed 500 characters"
        )
        String description,

        @NotBlank(message = "Unit of measure is required")
        @Size(
                max = 30,
                message = "Unit of measure cannot exceed 30 characters"
        )
        String unitOfMeasure

) {
}