package org.application.dto;

import java.time.LocalDateTime;

public record PackagingTypeDto(

        Long id,

        String name,
        String description,

        boolean active,

        LocalDateTime createdAt

) {
}