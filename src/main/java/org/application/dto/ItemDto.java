package org.application.dto;

import java.time.LocalDateTime;

public record ItemDto(

        Long id,

        String sku,
        String name,
        String description,
        String unitOfMeasure,

        boolean active,

        LocalDateTime createdAt,
        LocalDateTime updatedAt

) {
}