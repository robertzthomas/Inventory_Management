package org.application.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.application.security.OrganizationRoleType;

public record CreateInvitationRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotNull OrganizationRoleType role
) {
}
