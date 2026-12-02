package org.application.repo;

import jakarta.persistence.LockModeType;

import org.application.entity.InventoryBalance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface InventoryBalanceRepository
        extends JpaRepository<InventoryBalance, Long> {

    List<InventoryBalance> findAllByOrganization_Id(
            Long organizationId
    );

    List<InventoryBalance> findAllByOrganization_IdAndWarehouse_Id(
            Long organizationId,
            Long warehouseId
    );

    List<InventoryBalance> findAllByOrganization_IdAndWarehouse_IdAndLocation_Id(
            Long organizationId,
            Long warehouseId,
            Long locationId
    );

    List<InventoryBalance> findAllByOrganization_IdAndItem_Id(
            Long organizationId,
            Long itemId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<InventoryBalance> findByOrganization_IdAndWarehouse_IdAndLocation_IdAndItem_Id(
            Long organizationId,
            Long warehouseId,
            Long locationId,
            Long itemId
    );

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO inventory_balances (
                organization_id,
                warehouse_id,
                location_id,
                item_id,
                total_quantity,
                total_weight,
                pallet_count
            )
            VALUES (
                :organizationId,
                :warehouseId,
                :locationId,
                :itemId,
                :quantity,
                :weight,
                :palletCount
            ) AS incoming
            ON DUPLICATE KEY UPDATE
                total_quantity = inventory_balances.total_quantity + incoming.total_quantity,
                total_weight = inventory_balances.total_weight + incoming.total_weight,
                pallet_count = inventory_balances.pallet_count + incoming.pallet_count
            """, nativeQuery = true)
    void incrementBalance(
            @Param("organizationId") Long organizationId,
            @Param("warehouseId") Long warehouseId,
            @Param("locationId") Long locationId,
            @Param("itemId") Long itemId,
            @Param("quantity") BigDecimal quantity,
            @Param("weight") BigDecimal weight,
            @Param("palletCount") int palletCount
    );

    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE inventory_balances
            SET
                total_quantity = total_quantity - :quantity,
                total_weight = total_weight - :weight,
                pallet_count = pallet_count - :palletCount
            WHERE organization_id = :organizationId
                AND warehouse_id = :warehouseId
                AND location_id <=> :locationId
                AND item_id = :itemId
                AND total_quantity >= :quantity
                AND total_weight >= :weight
                AND pallet_count >= :palletCount
                AND :quantity >= 0
                AND :weight >= 0
                AND :palletCount > 0
            """, nativeQuery = true)
    int decrementBalance(
            @Param("organizationId") Long organizationId,
            @Param("warehouseId") Long warehouseId,
            @Param("locationId") Long locationId,
            @Param("itemId") Long itemId,
            @Param("quantity") BigDecimal quantity,
            @Param("weight") BigDecimal weight,
            @Param("palletCount") int palletCount
    );

    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE inventory_balances
            SET
                total_quantity = total_quantity + :quantityChange,
                total_weight = total_weight + :weightChange
            WHERE organization_id = :organizationId
                AND warehouse_id = :warehouseId
                AND location_id <=> :locationId
                AND item_id = :itemId
                AND total_quantity + :quantityChange >= 0
                AND total_weight + :weightChange >= 0
                AND pallet_count > 0
            """, nativeQuery = true)
    int adjustBalance(
            @Param("organizationId") Long organizationId,
            @Param("warehouseId") Long warehouseId,
            @Param("locationId") Long locationId,
            @Param("itemId") Long itemId,
            @Param("quantityChange") BigDecimal quantityChange,
            @Param("weightChange") BigDecimal weightChange
    );

    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM inventory_balances
                WHERE organization_id = :organizationId
                    AND warehouse_id = :warehouseId
                    AND (total_quantity <> 0 OR total_weight <> 0 OR pallet_count <> 0)
            )
            """, nativeQuery = true)
    int hasNonzeroBalance(
            @Param("organizationId") Long organizationId,
            @Param("warehouseId") Long warehouseId);
}
