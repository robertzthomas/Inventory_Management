package org.application.security;

import java.util.Arrays;
import java.util.Optional;

public enum OrganizationRoleType {

    ADMIN("Organization Administrator"),
    MANAGER("Warehouse Manager"),
    OPERATOR("Warehouse Operator"),
    VIEWER("Viewer");

    private final String displayName;

    OrganizationRoleType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static Optional<OrganizationRoleType> fromDisplayName(
            String displayName) {

        return Arrays.stream(values())
                .filter(role ->
                        role.displayName.equals(displayName))
                .findFirst();
    }
}