package org.application.service;

import org.application.dto.InventoryUnitDto;
import org.application.dto.InventoryPageDto;
import org.application.dto.InventoryOverviewDto;
import org.application.dto.InventoryFilterOptions;
import org.application.dto.InventoryLocationStock;
import org.application.dto.InventoryCatalogDto;
import org.application.dto.DailyReceivingDto;
import org.application.repo.WarehouseRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;
import org.application.entity.InventoryUnit;
import org.application.repo.InventoryUnitRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class InventoryService {

    private final InventoryUnitRepository inventoryUnitRepository;
    private final OrganizationContext organizationContext;
    private final WarehouseRepository warehouses;
    private final JdbcTemplate jdbc;
    private final PermissionService permissionService;

    public InventoryService(
            InventoryUnitRepository inventoryUnitRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService, WarehouseRepository warehouses, JdbcTemplate jdbc) {

        this.inventoryUnitRepository = inventoryUnitRepository;
        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
        this.warehouses = warehouses;
        this.jdbc = jdbc;
    }

    public List<InventoryUnit> getInventory(
            Long organizationId) {

        return inventoryUnitRepository
                .findAllByOrganization_Id(organizationId);
    }

    public List<InventoryUnit> getWarehouseInventory(
            Long organizationId,
            Long warehouseId) {

        return inventoryUnitRepository
                .findAllByOrganization_IdAndWarehouse_Id(
                        organizationId,
                        warehouseId
                );
    }

    public Optional<InventoryUnit> getByPalletNumber(
            Long organizationId,
            String palletNumber) {

        return inventoryUnitRepository
                .findByOrganization_IdAndPalletNumber(
                        organizationId,
                        palletNumber
                );
    }

    public Optional<InventoryUnit> getByLabelCode(
            Long organizationId,
            String labelCode) {

        return inventoryUnitRepository
                .findByOrganization_IdAndLabelCode(
                        organizationId,
                        labelCode
                );
    }

    public Optional<InventoryUnitDto> lookupLabel(String labelCode) {
        permissionService.requirePermission(Permission.VIEW_INVENTORY);
        String normalized = labelCode.strip();
        if (normalized.isEmpty() || normalized.length() > 150) {
            throw new IllegalArgumentException("Enter a label code of up to 150 characters");
        }
        return getByLabelCode(organizationContext.getCurrentOrganizationId(), normalized)
                .map(this::toDto);
    }

    public InventoryPageDto listUnits(Long warehouseId, Long locationId, Long itemId,
            String status, String search, int page, int size) {
        long organizationId = requireInventory();
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE
                || (warehouseId != null && warehouseId < 1) || (locationId != null && locationId < 0)
                || (itemId != null && itemId < 1)
                || (status != null && !Set.of("AVAILABLE", "STAGED", "SHIPPED", "ON_HAND").contains(status))) {
            throw new IllegalArgumentException("Invalid inventory filters or page");
        }
        String query = search == null || search.isBlank() ? null : search.strip().toLowerCase(Locale.ROOT);
        if (query != null && query.length() > 150) {
            throw new IllegalArgumentException("Inventory search cannot exceed 150 characters");
        }
        var result = inventoryUnitRepository.pageUnits(organizationId, warehouseId, locationId,
                itemId, status, query, PageRequest.of(page, size));
        var totals = inventoryUnitRepository.stockTotals(organizationId, warehouseId, locationId, itemId, status, query);
        return new InventoryPageDto(result.getContent().stream().map(this::toDto).toList(),
                result.getTotalElements(), page, result.getTotalPages(), totals);
    }

    public InventoryOverviewDto overview() {
        long organizationId = requireInventory();
        var total = inventoryUnitRepository.stockTotals(organizationId, null, null, null, null, null);
        return new InventoryOverviewDto(total,
                inventoryUnitRepository.productWeights(organizationId, PageRequest.of(0, 12)),
                inventoryUnitRepository.stockTotals(organizationId, null, 0L, null, null, null).onHand());
    }

    public List<InventoryLocationStock> stockByLocation() {
        return jdbc.query("""
                SELECT warehouse_id, location_id, COUNT(*) AS on_hand,
                       SUM(CASE WHEN status = 'AVAILABLE' THEN 1 ELSE 0 END) AS available,
                       COALESCE(SUM(net_weight), 0) AS weight
                FROM inventory_units
                WHERE organization_id = ? AND status IN ('AVAILABLE', 'STAGED')
                GROUP BY warehouse_id, location_id
                """, (row, index) -> new InventoryLocationStock(row.getLong("warehouse_id"),
                row.getObject("location_id", Long.class), row.getLong("on_hand"),
                row.getLong("available"), row.getBigDecimal("weight")), requireInventory());
    }

    public InventoryFilterOptions filterOptions() {
        long organizationId = requireInventory();
        var warehouseOptions = jdbc.query("""
                SELECT id, name, code FROM warehouses WHERE organization_id = ? ORDER BY name, id
                """, (row, index) -> new InventoryCatalogDto.WarehouseOption(
                row.getLong("id"), row.getString("name"), row.getString("code")), organizationId);
        var locationOptions = jdbc.query("""
                SELECT id, warehouse_id, name, code, location_type FROM locations
                WHERE organization_id = ? ORDER BY warehouse_id, code, id
                """, (row, index) -> new InventoryCatalogDto.LocationOption(row.getLong("id"),
                row.getLong("warehouse_id"), row.getString("name"), row.getString("code"),
                row.getString("location_type")), organizationId);
        var productOptions = jdbc.query("""
                SELECT id, name, sku, unit_of_measure FROM items WHERE organization_id = ? ORDER BY name, id
                """, (row, index) -> new InventoryCatalogDto.ItemOption(row.getLong("id"),
                row.getString("name"), row.getString("sku"), row.getString("unit_of_measure")), organizationId);
        return new InventoryFilterOptions(warehouseOptions, locationOptions, productOptions);
    }

    public DailyReceivingDto receivingToday(long warehouseId) {
        long organizationId = requireInventory();
        var warehouse = warehouses.findByOrganization_IdAndId(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse not found"));
        ZoneId zone = ZoneId.of(warehouse.getTimeZone());
        Instant now = Instant.now();
        var localNow = now.atZone(zone);
        var day = localNow.toLocalDate();
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN tx.transaction_type = 'RECEIVE' THEN 1 ELSE 0 END),0) AS unit_count,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'RECEIVE' THEN line.weight ELSE 0 END),0) AS weight,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'SHIP' THEN 1 ELSE 0 END),0) AS shipped,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'MOVE' THEN 1 ELSE 0 END),0) AS moved,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'ADJUST' THEN 1 ELSE 0 END),0) AS adjusted
                FROM inventory_transactions tx
                JOIN inventory_transaction_lines line
                    ON tx.organization_id = line.organization_id AND tx.id = line.transaction_id
                WHERE tx.organization_id = ? AND tx.warehouse_id = ?
                    AND ((tx.transaction_utc >= ? AND tx.transaction_utc <= ?)
                         OR (tx.transaction_utc IS NULL AND tx.transaction_date >= ? AND tx.transaction_date <= ?))
                """, (row, index) -> new DailyReceivingDto(day, zone.getId(),
                row.getLong("unit_count"), row.getBigDecimal("weight"), row.getLong("shipped"),
                row.getLong("moved"), row.getLong("adjusted")), organizationId, warehouseId,
                LocalDateTime.ofInstant(day.atStartOfDay(zone).toInstant(), ZoneOffset.UTC),
                LocalDateTime.ofInstant(now, ZoneOffset.UTC), day.atStartOfDay(), localNow.toLocalDateTime());
    }

    private long requireInventory() {
        permissionService.requirePermission(Permission.VIEW_INVENTORY);
        return organizationContext.getCurrentOrganizationId();
    }

    private InventoryUnitDto toDto(InventoryUnit unit) {

        return new InventoryUnitDto(
                unit.getPalletNumber(),
                unit.getItem().getName(),
                unit.getNetWeight(),
                unit.getLocation() != null
                        ? unit.getLocation().getName()
                        : "Unassigned",
                unit.getLocation() != null
                        ? unit.getLocation().getCode()
                        : "",
                formatStatus(unit.getStatus()),
                unit.getCreatedAt().toLocalDate().toString(),
                unit.getId(),
                unit.getWarehouse().getId(),
                unit.getLocation() != null
                        ? unit.getLocation().getId()
                        : null,
                unit.getGrossWeight(),
                unit.getTareWeight(),
                unit.getPackageCount(),
                unit.getQuantity(),
                unit.getItem().getId(), unit.getItem().getSku(), unit.getWarehouse().getName()
        );
    }

    private String formatStatus(String status) {
        return switch (status) {
            case "AVAILABLE" -> "In warehouse";
            case "SHIPPED" -> "Shipped";
            case "STAGED" -> "Staged";
            default -> status;
        };
    }
}