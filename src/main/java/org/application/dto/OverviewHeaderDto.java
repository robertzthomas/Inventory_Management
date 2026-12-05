package org.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OverviewHeaderDto(
        @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 400) String message,
        boolean warning
) {
}
