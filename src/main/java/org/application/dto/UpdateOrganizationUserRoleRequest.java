package org.application.dto;

import jakarta.validation.constraints.NotNull;
import org.application.security.OrganizationRoleType;

public record UpdateOrganizationUserRoleRequest(@NotNull OrganizationRoleType role) {
}
