package org.application.security;

import org.application.entity.Warehouse;
import org.application.repo.WarehouseRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class PermissionService {

    private final OrganizationContext organizationContext;

    private final WarehouseRepository warehouses;

    public PermissionService(OrganizationContext organizationContext, WarehouseRepository warehouses) {
        this.organizationContext = organizationContext;
        this.warehouses = warehouses;
    }

    public Optional<Warehouse> getHomeWarehouse() {
        var membership = organizationContext.getCurrentMembership();
        Long organizationId = membership.getOrganization().getId();
        Long home = membership.getHomeWarehouseId();
        return home == null ? warehouses.findFirstByOrganization_IdOrderByIdAsc(organizationId)
                : warehouses.findByOrganization_IdAndId(organizationId, home);
    }

    public Long getHomeWarehouseId() {
        return getHomeWarehouse().map(Warehouse::getId).orElse(null);
    }

    public void requireWarehouseWrite(Long warehouseId) {
        Long home = getHomeWarehouseId();
        if (home == null || !Objects.equals(home, warehouseId)) {
            throw new AccessDeniedException("This warehouse is read only for your account");
        }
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