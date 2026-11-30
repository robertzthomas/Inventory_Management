package org.application.service;

import org.application.entity.PackagingType;
import org.application.repo.PackagingTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class PackagingTypeService {

    private final PackagingTypeRepository packagingTypeRepository;

    public PackagingTypeService(
            PackagingTypeRepository packagingTypeRepository) {

        this.packagingTypeRepository = packagingTypeRepository;
    }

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
}