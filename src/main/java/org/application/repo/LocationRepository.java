package org.application.repo;

import org.application.entity.Location;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    @EntityGraph(attributePaths = "warehouse")
    List<Location> findAllByOrganization_IdOrderByWarehouse_IdAscCodeAsc(Long organizationId);

    @EntityGraph(attributePaths = {"warehouse", "parentLocation"})
    List<Location> findAllByOrganization_IdAndWarehouse_IdOrderByCodeAsc(Long organizationId, Long warehouseId);

    List<Location> findAllByOrganization_IdAndWarehouse_Id(Long organizationId, Long warehouseId);

    Optional<Location> findByOrganization_IdAndId(Long organizationId, Long locationId);

    boolean existsByOrganization_IdAndWarehouse_IdAndCodeIgnoreCaseAndIdNot(
            Long organizationId, Long warehouseId, String code, Long locationId);

    @Query("""
            select location.warehouse.id from Location location
            where location.organization.id = :organizationId and location.id = :locationId
            """)
    Optional<Long> findWarehouseId(
            @Param("organizationId") Long organizationId, @Param("locationId") Long locationId);
}
