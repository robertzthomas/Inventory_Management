package org.application.dto;

import java.time.LocalDateTime;

public record OrganizationUserDto(
        Long id,
        String email,
        String firstName,
        String lastName,
        String role,
        boolean membershipActive,
        boolean accountEnabled,
        LocalDateTime joinedAt,
        LocalDateTime removedAt
) {
}
