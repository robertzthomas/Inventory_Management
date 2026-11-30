package org.application.repo;

import org.application.entity.PackagingType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PackagingTypeRepository
        extends JpaRepository<PackagingType, Long> {

    List<PackagingType>
    findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
            Long organizationId
    );

    Optional<PackagingType>
    findByOrganization_IdAndIdAndActiveTrue(
            Long organizationId,
            Long packagingTypeId
    );

    boolean existsByOrganization_IdAndNameIgnoreCase(
            Long organizationId,
            String name
    );
}