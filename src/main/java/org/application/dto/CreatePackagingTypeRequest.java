package org.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreatePackagingTypeRequest(

        @NotBlank(message = "Packaging type name is required")
        @Size(
                max = 100,
                message = "Packaging type name cannot exceed 100 characters"
        )
        String name,

        @Size(
                max = 255,
                message = "Description cannot exceed 255 characters"
        )
        String description

) {
}