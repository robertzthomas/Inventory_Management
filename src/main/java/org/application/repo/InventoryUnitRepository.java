package org.application.repo;

import jakarta.persistence.LockModeType;

import org.application.entity.InventoryUnit;
import org.application.dto.InventoryScopeDto;
import org.application.dto.InventoryOverviewDto.ProductWeight;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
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

    @Query(value = """
            SELECT unit.* FROM inventory_label_aliases alias
            JOIN inventory_units unit ON unit.organization_id = alias.organization_id AND unit.id = alias.inventory_unit_id
            WHERE alias.organization_id = :organizationId AND alias.label_code = :labelCode
            """, nativeQuery = true)
    Optional<InventoryUnit> findByLabelAlias(Long organizationId, String labelCode);

    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM inventory_units WHERE organization_id = :organizationId AND label_code = :labelCode)
                OR EXISTS (SELECT 1 FROM inventory_label_aliases WHERE organization_id = :organizationId AND label_code = :labelCode)
            """, nativeQuery = true)
    int countLabelCodeMatches(Long organizationId, String labelCode);

    default boolean labelCodeExists(Long organizationId, String labelCode) {
        return countLabelCodeMatches(organizationId, labelCode) != 0;
    }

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


    boolean existsByOrganization_IdAndItem_Id(
            Long organizationId,
            Long itemId
    );

    boolean existsByOrganization_IdAndWarehouse_IdAndStatusNotIn(
            Long organizationId, Long warehouseId, Collection<String> statuses);

    boolean existsByOrganization_IdAndWarehouse_IdAndLocation_IdAndStatusNotIn(
            Long organizationId, Long warehouseId, Long locationId, Collection<String> statuses);

    @Query("""
            select unit.warehouse.id from InventoryUnit unit
            where unit.organization.id = :organizationId and unit.id = :inventoryUnitId
            """)
    Optional<Long> findWarehouseId(
            @Param("organizationId") Long organizationId,
            @Param("inventoryUnitId") Long inventoryUnitId);

    String SCOPE_FILTERS = """
            from InventoryUnit unit join unit.item item left join unit.location location
            where unit.organization.id = :organizationId
              and unit.status <> 'VOIDED'
              and (:warehouseId is null or unit.warehouse.id = :warehouseId)
              and (:locationId is null or coalesce(location.id, 0) = :locationId)
              and (:itemId is null or item.id = :itemId)
              and (:status is null or unit.status = :status
                   or (:status = 'ON_HAND' and unit.status in ('AVAILABLE', 'STAGED')))
              and (:search is null or locate(:search, lower(unit.palletNumber)) > 0
                   or locate(:search, lower(item.name)) > 0 or locate(:search, lower(item.sku)) > 0
                   or locate(:search, lower(location.code)) > 0 or locate(:search, lower(location.name)) > 0
                   or locate(:search, lower(unit.labelCode)) > 0)
            """;

    @EntityGraph(attributePaths = {"location", "item"})
    @Query(value = "select unit " + SCOPE_FILTERS,
            countQuery = "select count(unit.id) " + SCOPE_FILTERS)
    Page<InventoryUnit> pageUnits(Long organizationId, Long warehouseId, Long locationId,
            Long itemId, String status, String search, Pageable pageable);

    @Query("""
            select new org.application.dto.InventoryScopeDto(
                count(unit.id),
                coalesce(sum(case when unit.status = 'AVAILABLE' then 1L else 0L end), 0L),
                coalesce(sum(unit.netWeight), 0BD), count(distinct item.id), count(distinct location.id),
                coalesce(sum(case when unit.status = 'AVAILABLE' then unit.netWeight else 0BD end), 0BD),
                count(distinct case when unit.status = 'AVAILABLE' then item.id else null end))
            """ + SCOPE_FILTERS + " and unit.status in ('AVAILABLE', 'STAGED')")
    InventoryScopeDto stockTotals(Long organizationId, Long warehouseId, Long locationId,
            Long itemId, String status, String search);

    @Query("""
            select new org.application.dto.InventoryOverviewDto$ProductWeight(
                item.name, sum(unit.netWeight))
            from InventoryUnit unit join unit.item item
            where unit.organization.id = :organizationId and unit.status in ('AVAILABLE', 'STAGED')
                and (:availableOnly = false or unit.status = 'AVAILABLE')
                and (:warehouseId is null or unit.warehouse.id = :warehouseId)
            group by item.id, item.name
            order by sum(unit.netWeight) desc, item.id
            """)
    List<ProductWeight> productWeights(Long organizationId, Long warehouseId, boolean availableOnly, Pageable pageable);
}
