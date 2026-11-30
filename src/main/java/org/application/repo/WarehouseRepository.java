package org.application.repo;

import org.application.entity.Warehouse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WarehouseRepository
        extends JpaRepository<Warehouse, Long> {

    List<Warehouse> findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
            Long organizationId
    );

    Optional<Warehouse> findByOrganization_IdAndIdAndActiveTrue(
            Long organizationId,
            Long warehouseId
    );

    boolean existsByOrganization_IdAndCodeIgnoreCase(
            Long organizationId,
            String code
    );
}