package org.application.dto;

import java.time.LocalDateTime;

public record LocationDto(
        Long id,
        Long warehouseId,
        String warehouseName,
        Long parentLocationId,
        String name,
        String code,
        String locationType,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
