package org.application.dto;

import java.time.LocalDateTime;

public record WarehouseDto(
        Long id,
        String name,
        String code,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String postalCode,
        String country,
        String timeZone,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
