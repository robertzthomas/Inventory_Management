package org.application.service;

import org.application.dto.OverviewHeaderDto;
import org.application.entity.Organization;
import org.application.repo.OrganizationRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OverviewHeaderService {

    private final OrganizationRepository organizations;
    private final OrganizationContext context;
    private final PermissionService permissions;

    public OverviewHeaderService(
            OrganizationRepository organizations, OrganizationContext context, PermissionService permissions) {
        this.organizations = organizations;
        this.context = context;
        this.permissions = permissions;
    }

    public OverviewHeaderDto getHeader() {
        permissions.requirePermission(Permission.VIEW_INVENTORY);
        return organizations.findByIdAndActiveTrue(context.getCurrentOrganizationId())
                .map(this::toDto).orElseThrow();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OverviewHeaderDto update(OverviewHeaderDto request) {
        permissions.requirePermission(Permission.MANAGE_ORGANIZATION_SETTINGS);
        var organization = organizations.findLockedByIdAndActiveTrue(context.getCurrentOrganizationId())
                .orElseThrow();
        organization.setOverviewHeader(request.title().strip(), request.message().strip(), request.warning());
        return toDto(organization);
    }

    private OverviewHeaderDto toDto(Organization organization) {
        return new OverviewHeaderDto(
                organization.getOverviewTitle(), organization.getOverviewMessage(), organization.isOverviewWarning());
    }
}
