package org.application.repo;

import org.application.entity.InventoryTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InventoryTransactionRepository
        extends JpaRepository<InventoryTransaction, Long> {

    @EntityGraph(attributePaths = {"warehouse", "performedBy"})
    @Query("""
            select tx from InventoryTransaction tx
            where tx.organization.id = :organizationId
                and (:warehouseId is null or tx.warehouse.id = :warehouseId)
                and (:type is null or tx.transactionType = :type)
            order by tx.transactionDate desc, tx.id desc
            """)
    Page<InventoryTransaction> findHistory(Long organizationId, Long warehouseId, String type, Pageable pageable);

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