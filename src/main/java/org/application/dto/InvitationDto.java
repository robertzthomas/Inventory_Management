package org.application.dto;

import java.time.Instant;

public record InvitationDto(Long id, String email, String role, Instant expiresAt, String status) {
}
