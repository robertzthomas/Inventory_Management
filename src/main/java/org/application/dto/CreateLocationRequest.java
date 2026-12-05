package org.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateLocationRequest(
        @NotNull @Positive Long warehouseId,
        @Positive Long parentLocationId,
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 50) String code,
        @Size(max = 30) String locationType
) {
}
