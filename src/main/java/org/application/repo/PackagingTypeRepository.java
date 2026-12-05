package org.application.repo;

import jakarta.persistence.LockModeType;

import org.application.entity.PackagingType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PackagingTypeRepository
        extends JpaRepository<PackagingType, Long> {

    // Inventory catalog

    List<PackagingType>
    findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
            Long organizationId
    );

    Optional<PackagingType>
    findByOrganization_IdAndIdAndActiveTrue(
            Long organizationId,
            Long packagingTypeId
    );


    // Catalog management

    List<PackagingType>
    findAllByOrganization_IdOrderByNameAsc(
            Long organizationId
    );

    Optional<PackagingType> findByOrganization_IdAndId(
            Long organizationId,
            Long packagingTypeId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PackagingType> findLockedByOrganization_IdAndId(
            Long organizationId,
            Long packagingTypeId
    );


    // Packaging type name uniqueness

    boolean existsByOrganization_IdAndNameIgnoreCase(
            Long organizationId,
            String name
    );

    boolean existsByOrganization_IdAndNameIgnoreCaseAndIdNot(
            Long organizationId,
            String name,
            Long packagingTypeId
    );

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<PackagingType> findLockedByOrganization_IdAndIdAndActiveTrue(Long organizationId, Long id);
}
