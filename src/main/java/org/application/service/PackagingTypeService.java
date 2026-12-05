package org.application.service;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.application.dto.CreatePackagingTypeRequest;
import org.application.dto.UpdatePackagingTypeRequest;
import org.application.dto.PackagingTypeDto;

import org.application.entity.Organization;
import org.application.entity.PackagingType;

import org.application.repo.OrganizationRepository;
import org.application.repo.PackagingTypeRepository;

import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import java.util.Optional;

@Service
@Validated
@Transactional(readOnly = true)
public class PackagingTypeService {

    private final PackagingTypeRepository packagingTypeRepository;
    private final OrganizationRepository organizationRepository;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    private final EntityManager entityManager;

    public PackagingTypeService(
            PackagingTypeRepository packagingTypeRepository,
            OrganizationRepository organizationRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService,
            EntityManager entityManager) {

        this.packagingTypeRepository = packagingTypeRepository;
        this.organizationRepository = organizationRepository;
        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
        this.entityManager = entityManager;
    }


    // Inventory catalog

    public List<PackagingType> getActivePackagingTypes(
            Long organizationId) {

        return packagingTypeRepository
                .findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
                        organizationId
                );
    }

    public Optional<PackagingType> getActivePackagingType(
            Long organizationId,
            Long packagingTypeId) {

        return packagingTypeRepository
                .findByOrganization_IdAndIdAndActiveTrue(
                        organizationId,
                        packagingTypeId
                );
    }

    public List<String> getActivePackagingTypeNames(
            Long organizationId) {

        return getActivePackagingTypes(organizationId)
                .stream()
                .map(PackagingType::getName)
                .toList();
    }


    // Catalog management

    public List<PackagingTypeDto> getPackagingTypes() {

        permissionService.requirePermission(
                Permission.MANAGE_PACKAGING_TYPES
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        return packagingTypeRepository
                .findAllByOrganization_IdOrderByNameAsc(
                        organizationId
                )
                .stream()
                .map(this::toDto)
                .toList();
    }

    public PackagingTypeDto getPackagingType(
            Long packagingTypeId) {

        permissionService.requirePermission(
                Permission.MANAGE_PACKAGING_TYPES
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        PackagingType packagingType = packagingTypeRepository
                .findByOrganization_IdAndId(
                        organizationId,
                        packagingTypeId
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Packaging type not found"
                ));

        return toDto(packagingType);
    }


    // Create packaging type

    @Transactional
    public PackagingTypeDto createPackagingType(
            @NotNull @Valid CreatePackagingTypeRequest request) {

        permissionService.requirePermission(
                Permission.MANAGE_PACKAGING_TYPES
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        Organization organization = organizationRepository
                .findByIdAndActiveTrue(organizationId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Active organization not found"
                ));

        String name = request.name().strip();

        if (packagingTypeRepository
                .existsByOrganization_IdAndNameIgnoreCase(
                        organizationId,
                        name
                )) {

            throw new IllegalArgumentException(
                    "A packaging type with this name already exists"
            );
        }

        PackagingType packagingType = new PackagingType(
                organization,
                name
        );

        packagingType.setDescription(
                normalizeOptionalText(request.description())
        );

        packagingType.setActive(true);

        return saveAndReturn(packagingType);
    }


    // Update packaging type

    @Transactional
    public PackagingTypeDto updatePackagingType(
            Long packagingTypeId,
            @NotNull @Valid UpdatePackagingTypeRequest request) {

        permissionService.requirePermission(
                Permission.MANAGE_PACKAGING_TYPES
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        PackagingType packagingType = findLockedPackagingType(
                organizationId,
                packagingTypeId
        );

        String name = request.name().strip();

        if (packagingTypeRepository
                .existsByOrganization_IdAndNameIgnoreCaseAndIdNot(
                        organizationId,
                        name,
                        packagingTypeId
                )) {

            throw new IllegalArgumentException(
                    "A packaging type with this name already exists"
            );
        }

        packagingType.setName(name);

        packagingType.setDescription(
                normalizeOptionalText(request.description())
        );

        return saveAndReturn(packagingType);
    }


    // Packaging type activation and deactivation

    @Transactional
    public PackagingTypeDto deactivatePackagingType(
            Long packagingTypeId) {

        return updateActiveStatus(
                packagingTypeId,
                false
        );
    }

    @Transactional
    public PackagingTypeDto activatePackagingType(
            Long packagingTypeId) {

        return updateActiveStatus(
                packagingTypeId,
                true
        );
    }

    private PackagingTypeDto updateActiveStatus(
            Long packagingTypeId,
            boolean active) {

        permissionService.requirePermission(
                Permission.MANAGE_PACKAGING_TYPES
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        PackagingType packagingType = findLockedPackagingType(
                organizationId,
                packagingTypeId
        );

        if (packagingType.isActive() == active) {
            return toDto(packagingType);
        }

        packagingType.setActive(active);

        return saveAndReturn(packagingType);
    }


    // Persistence helpers

    private PackagingType findLockedPackagingType(
            Long organizationId,
            Long packagingTypeId) {

        return packagingTypeRepository
                .findLockedByOrganization_IdAndId(
                        organizationId,
                        packagingTypeId
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Packaging type not found"
                ));
    }

    private PackagingTypeDto saveAndReturn(
            PackagingType packagingType) {

        PackagingType savedPackagingType =
                packagingTypeRepository.saveAndFlush(
                        packagingType
                );

        entityManager.refresh(savedPackagingType);

        return toDto(savedPackagingType);
    }


    // Normalization helpers

    private String normalizeOptionalText(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.strip();
    }


    // DTO mapping

    private PackagingTypeDto toDto(
            PackagingType packagingType) {

        return new PackagingTypeDto(
                packagingType.getId(),

                packagingType.getName(),
                packagingType.getDescription(),

                packagingType.isActive(),

                packagingType.getCreatedAt()
        );
    }
}