package org.application.repo;

import jakarta.persistence.LockModeType;

import org.application.entity.InventoryUnit;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InventoryUnitRepository
        extends JpaRepository<InventoryUnit, Long> {

    @EntityGraph(attributePaths = {
            "warehouse",
            "location",
            "item",
            "packagingType"
    })
    List<InventoryUnit> findAllByOrganization_Id(
            Long organizationId
    );

    @EntityGraph(attributePaths = {
            "warehouse",
            "location",
            "item",
            "packagingType"
    })
    List<InventoryUnit> findAllByOrganization_IdAndWarehouse_Id(
            Long organizationId,
            Long warehouseId
    );

    Optional<InventoryUnit> findByOrganization_IdAndPalletNumber(
            Long organizationId,
            String palletNumber
    );

    Optional<InventoryUnit> findByOrganization_IdAndLabelCode(
            Long organizationId,
            String labelCode
    );

    Optional<InventoryUnit> findByOrganization_IdAndId(
            Long organizationId,
            Long inventoryUnitId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InventoryUnit> findLockedByOrganization_IdAndId(
            Long organizationId,
            Long inventoryUnitId
    );

    boolean existsByOrganization_IdAndPalletNumberIgnoreCase(
            Long organizationId,
            String palletNumber
    );

    boolean existsByOrganization_IdAndLabelCodeIgnoreCase(
            Long organizationId,
            String labelCode
    );

    boolean existsByOrganization_IdAndItem_Id(
            Long organizationId,
            Long itemId
    );

    boolean existsByOrganization_IdAndWarehouse_IdAndStatusNot(
            Long organizationId, Long warehouseId, String status);
}
