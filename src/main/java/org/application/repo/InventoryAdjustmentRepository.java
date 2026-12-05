package org.application.repo;

import org.application.entity.InventoryAdjustment;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InventoryAdjustmentRepository
        extends JpaRepository<InventoryAdjustment, Long> {

    @EntityGraph(attributePaths = {
            "transactionLine",
            "transactionLine.inventoryUnit",
            "transactionLine.transaction"
    })
    Optional<InventoryAdjustment> findByOrganization_IdAndId(
            Long organizationId,
            Long adjustmentId
    );

    @EntityGraph(attributePaths = {
            "transactionLine",
            "transactionLine.inventoryUnit",
            "transactionLine.transaction"
    })
    Optional<InventoryAdjustment> findByOrganization_IdAndTransactionLine_Id(
            Long organizationId,
            Long transactionLineId
    );

    @EntityGraph(attributePaths = {
            "transactionLine",
            "transactionLine.inventoryUnit",
            "transactionLine.transaction"
    })
    Page<InventoryAdjustment> findAllByOrganization_IdOrderByCreatedAtDescIdDesc(
            Long organizationId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {
            "transactionLine",
            "transactionLine.inventoryUnit",
            "transactionLine.transaction"
    })
    Page<InventoryAdjustment> findAllByOrganization_IdAndTransactionLine_InventoryUnit_IdOrderByCreatedAtDescIdDesc(
            Long organizationId,
            Long inventoryUnitId,
            Pageable pageable
    );
}