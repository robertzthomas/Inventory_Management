package org.application.security;

import java.util.Map;
import java.util.Set;

public final class RolePermissions {

    private static final Map<OrganizationRoleType, Set<Permission>>
            ROLE_PERMISSIONS = Map.of(

            OrganizationRoleType.ADMIN, Set.of(
                    Permission.values()
            ),

            OrganizationRoleType.MANAGER, Set.of(
                    Permission.VIEW_INVENTORY,
                    Permission.RECEIVE_INVENTORY,
                    Permission.MOVE_INVENTORY,
                    Permission.SHIP_INVENTORY,
                    Permission.ADJUST_INVENTORY,
                    Permission.VIEW_ANALYTICS,
                    Permission.MANAGE_ITEMS,
                    Permission.MANAGE_PACKAGING_TYPES,
                    Permission.MANAGE_LOCATIONS
            ),

            OrganizationRoleType.OPERATOR, Set.of(
                    Permission.VIEW_INVENTORY,
                    Permission.RECEIVE_INVENTORY,
                    Permission.MOVE_INVENTORY,
                    Permission.SHIP_INVENTORY,
                    Permission.VIEW_ANALYTICS
            ),

            OrganizationRoleType.VIEWER, Set.of(
                    Permission.VIEW_INVENTORY,
                    Permission.VIEW_ANALYTICS
            )
    );

    private RolePermissions() {
    }

    public static Set<Permission> getPermissions(
            OrganizationRoleType role) {

        if (role == null) {
            return Set.of();
        }

        return ROLE_PERMISSIONS.getOrDefault(role, Set.of());
    }

    public static boolean hasPermission(
            OrganizationRoleType role,
            Permission permission) {

        return permission != null
                && getPermissions(role).contains(permission);
    }
}