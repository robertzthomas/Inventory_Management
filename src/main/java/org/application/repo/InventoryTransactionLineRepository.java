package org.application.repo;

import org.application.entity.InventoryTransactionLine;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InventoryTransactionLineRepository
        extends JpaRepository<InventoryTransactionLine, Long> {

    @EntityGraph(attributePaths = {
            "inventoryUnit",
            "fromLocation",
            "toLocation"
    })
    List<InventoryTransactionLine> findAllByOrganization_IdAndTransaction_IdOrderByIdAsc(
            Long organizationId,
            Long transactionId
    );

    @EntityGraph(attributePaths = {
            "transaction",
            "fromLocation",
            "toLocation"
    })
    Page<InventoryTransactionLine>
    findAllByOrganization_IdAndInventoryUnit_IdOrderByCreatedAtDescIdDesc(
            Long organizationId,
            Long inventoryUnitId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {
            "transaction",
            "inventoryUnit",
            "fromLocation",
            "toLocation"
    })
    Optional<InventoryTransactionLine> findByOrganization_IdAndId(
            Long organizationId,
            Long transactionLineId
    );
}