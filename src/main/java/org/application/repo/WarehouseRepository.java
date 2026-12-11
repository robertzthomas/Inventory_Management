package org.application.repo;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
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

    Optional<Warehouse> findFirstByOrganization_IdOrderByIdAsc(Long organizationId);

    List<Warehouse> findAllByOrganization_IdOrderByNameAscIdAsc(Long organizationId);

    Optional<Warehouse> findByOrganization_IdAndId(Long organizationId, Long warehouseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Warehouse> findLockedByOrganization_IdAndId(Long organizationId, Long warehouseId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Warehouse> findLockedByOrganization_IdAndIdAndActiveTrue(
            Long organizationId, Long warehouseId);

    boolean existsByOrganization_IdAndCodeIgnoreCaseAndIdNot(
            Long organizationId, String code, Long warehouseId);
}
