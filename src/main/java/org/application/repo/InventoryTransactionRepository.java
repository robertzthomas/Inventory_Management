package org.application.repo;

import org.application.entity.InventoryTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InventoryTransactionRepository
        extends JpaRepository<InventoryTransaction, Long> {

    @EntityGraph(attributePaths = {
            "warehouse",
            "performedBy"
    })
    Page<InventoryTransaction>
    findAllByOrganization_IdOrderByTransactionDateDescIdDesc(
            Long organizationId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {
            "warehouse",
            "performedBy"
    })
    Page<InventoryTransaction>
    findAllByOrganization_IdAndWarehouse_IdOrderByTransactionDateDescIdDesc(
            Long organizationId,
            Long warehouseId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {
            "warehouse",
            "performedBy"
    })
    Page<InventoryTransaction>
    findAllByOrganization_IdAndTransactionTypeOrderByTransactionDateDescIdDesc(
            Long organizationId,
            String transactionType,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {
            "warehouse",
            "performedBy"
    })
    Page<InventoryTransaction>
    findAllByOrganization_IdAndPerformedBy_IdOrderByTransactionDateDescIdDesc(
            Long organizationId,
            Long userId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {
            "warehouse",
            "performedBy"
    })
    Optional<InventoryTransaction> findByOrganization_IdAndId(
            Long organizationId,
            Long transactionId
    );
}