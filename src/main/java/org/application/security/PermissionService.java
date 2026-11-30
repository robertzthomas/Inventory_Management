package org.application.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
@Transactional(readOnly = true)
public class PermissionService {

    private final OrganizationContext organizationContext;

    public PermissionService(
            OrganizationContext organizationContext) {

        this.organizationContext = organizationContext;
    }

    public Set<Permission> getCurrentPermissions() {

        String roleName = organizationContext.getCurrentRoleName();

        return OrganizationRoleType.fromDisplayName(roleName)
                .map(RolePermissions::getPermissions)
                .orElseGet(Set::of);
    }

    public boolean hasPermission(Permission permission) {

        return permission != null
                && getCurrentPermissions().contains(permission);
    }

    public void requirePermission(Permission permission) {

        if (!hasPermission(permission)) {
            throw new AccessDeniedException(
                    "Insufficient permissions"
            );
        }
    }
}