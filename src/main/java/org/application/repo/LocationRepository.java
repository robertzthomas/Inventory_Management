package org.application.repo;

import org.application.entity.Location;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LocationRepository extends JpaRepository<Location, Long> {

    List<Location> findAllByOrganization_IdAndActiveTrueOrderByCodeAsc(
            Long organizationId
    );

    List<Location> findAllByOrganization_IdAndWarehouse_IdAndActiveTrueOrderByCodeAsc(
            Long organizationId,
            Long warehouseId
    );

    Optional<Location> findByOrganization_IdAndWarehouse_IdAndIdAndActiveTrue(
            Long organizationId,
            Long warehouseId,
            Long locationId
    );

    boolean existsByOrganization_IdAndWarehouse_IdAndCodeIgnoreCase(
            Long organizationId,
            Long warehouseId,
            String code
    );

    boolean existsByOrganization_IdAndWarehouse_IdAndActiveTrue(
            Long organizationId, Long warehouseId);
}
