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
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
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
                ).or(() -> inventoryUnitRepository.findByLabelAlias(organizationId, labelCode));
    }

    public Optional<InventoryUnitDto> lookupLabel(String labelCode, Long warehouseId) {
        permissionService.requirePermission(Permission.VIEW_INVENTORY);
        String normalized = labelCode.strip();
        if (normalized.isEmpty() || normalized.length() > 150) {
            throw new IllegalArgumentException("Enter a label code of up to 150 characters");
        }
        return getByLabelCode(organizationContext.getCurrentOrganizationId(), normalized)
                .filter(unit -> !"VOIDED".equals(unit.getStatus()))
                .filter(unit -> warehouseId == null || warehouseId.equals(unit.getWarehouse().getId()))
                .map(this::toDto);
    }

    public InventoryPageDto listUnits(Long warehouseId, Long locationId, Long itemId,
            String status, String search, int page, int size, String sortBy, Sort.Direction direction) {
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
        Sort sort = switch (sortBy) {
            case "pallet" -> naturalInventorySort(direction, "unit.palletNumber");
            case "product" -> naturalInventorySort(direction, "item.name").and(naturalInventorySort(direction, "item.sku"));
            case "location" -> naturalInventorySort(direction, "unit.warehouse.name")
                    .and(naturalInventorySort(direction, "coalesce(location.code, 'Unassigned')"));
            case "weight" -> JpaSort.unsafe(direction, "unit.netWeight");
            case "status" -> JpaSort.unsafe(direction, "unit.status");
            case "received" -> JpaSort.unsafe(direction, "unit.createdAt");
            case "actions" -> JpaSort.unsafe(direction, "(case when unit.status = 'AVAILABLE' then 1 else 0 end)");
            default -> throw new IllegalArgumentException("Invalid inventory sort column");
        };
        sort = sort.and(JpaSort.unsafe(Sort.Direction.DESC, "unit.id"));
        var result = inventoryUnitRepository.pageUnits(organizationId, warehouseId, locationId,
                itemId, status, query, PageRequest.of(page, size, sort));
        var totals = inventoryUnitRepository.stockTotals(organizationId, warehouseId, locationId, itemId, status, query);
        return new InventoryPageDto(result.getContent().stream().map(this::toDto).toList(),
                result.getTotalElements(), page, result.getTotalPages(), totals);
    }

    private Sort naturalInventorySort(Sort.Direction direction, String field) {
        // Compare the text prefix before its trailing number so P2 sorts before P10.
        return JpaSort.unsafe(direction,
                "function('regexp_replace', " + field + ", '[0-9]+$', '')",
                "function('lpad', function('regexp_substr', " + field + ", '[0-9]+$'), 150, '0')",
                field);
    }

    public InventoryOverviewDto overview(Long warehouseId, boolean availableOnly) {
        long organizationId = requireInventory();
        String status = availableOnly ? "AVAILABLE" : null;
        var total = inventoryUnitRepository.stockTotals(organizationId, warehouseId, null, null, status, null);
        return new InventoryOverviewDto(total,
                inventoryUnitRepository.productWeights(organizationId, warehouseId, availableOnly, PageRequest.of(0, 12)),
                inventoryUnitRepository.stockTotals(organizationId, warehouseId, 0L, null, status, null).onHand());
    }

    public List<InventoryLocationStock> stockByLocation(Long warehouseId) {
        return jdbc.query("""
                SELECT warehouse_id, location_id, COUNT(*) AS on_hand,
                       SUM(CASE WHEN status = 'AVAILABLE' THEN 1 ELSE 0 END) AS available,
                       COALESCE(SUM(net_weight), 0) AS weight,
                       COALESCE(SUM(CASE WHEN status = 'AVAILABLE' THEN net_weight ELSE 0 END), 0) AS available_weight
                FROM inventory_units
                WHERE organization_id = ? AND (? IS NULL OR warehouse_id = ?)
                    AND status IN ('AVAILABLE', 'STAGED')
                GROUP BY warehouse_id, location_id
                """, (row, index) -> new InventoryLocationStock(row.getLong("warehouse_id"),
                row.getObject("location_id", Long.class), row.getLong("on_hand"),
                row.getLong("available"), row.getBigDecimal("weight"), row.getBigDecimal("available_weight")),
                requireInventory(), warehouseId, warehouseId);
    }

    public InventoryFilterOptions filterOptions() {
        long organizationId = requireInventory();
        var warehouseOptions = jdbc.query("""
                SELECT id, name, code, next_supersack_label FROM warehouses WHERE organization_id = ? ORDER BY name, id
                """, (row, index) -> new InventoryCatalogDto.WarehouseOption(
                row.getLong("id"), row.getString("name"), row.getString("code"),
                row.getObject("next_supersack_label") != null), organizationId);
        var locationOptions = jdbc.query("""
                SELECT l.id, l.warehouse_id, l.name, l.code, l.location_type FROM locations l
                JOIN warehouses w ON w.organization_id = l.organization_id AND w.id = l.warehouse_id
                WHERE l.organization_id = ? AND l.active AND w.active ORDER BY l.warehouse_id, l.code, l.id
                """, (row, index) -> new InventoryCatalogDto.LocationOption(row.getLong("id"),
                row.getLong("warehouse_id"), row.getString("name"), row.getString("code"),
                row.getString("location_type")), organizationId);
        var productOptions = jdbc.query("""
                SELECT id, name, sku, unit_of_measure FROM items WHERE organization_id = ? ORDER BY name, id
                """, (row, index) -> new InventoryCatalogDto.ItemOption(row.getLong("id"),
                row.getString("name"), row.getString("sku"), row.getString("unit_of_measure")), organizationId);
        return new InventoryFilterOptions(warehouseOptions, locationOptions, productOptions);
    }

    public DailyReceivingDto receivingToday(Long warehouseId) {
        long organizationId = requireInventory();
        var warehouse = warehouseId == null ? null : warehouses.findByOrganization_IdAndId(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse not found"));
        ZoneId zone = warehouse == null ? ZoneId.of("UTC") : ZoneId.of(warehouse.getTimeZone());
        Instant now = Instant.now();
        var localNow = now.atZone(zone);
        var day = localNow.toLocalDate();
        var startUtc = LocalDateTime.ofInstant(day.atStartOfDay(zone).toInstant(), ZoneOffset.UTC);
        var endUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        if (warehouse == null) {
            return companyReceivingToday(organizationId, startUtc, endUtc);
        }
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN tx.transaction_type = 'RECEIVE' THEN 1 ELSE 0 END),0) AS unit_count,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'RECEIVE' THEN line.weight ELSE 0 END),0) AS weight,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'SHIP' THEN 1 ELSE 0 END),0) AS shipped,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'MOVE' THEN 1 ELSE 0 END),0) AS moved,
                       COALESCE(SUM(CASE WHEN tx.transaction_type = 'ADJUST' THEN 1 ELSE 0 END),0) AS adjusted
                FROM inventory_transactions tx
                JOIN inventory_transaction_lines line
                    ON tx.organization_id = line.organization_id AND tx.id = line.transaction_id
                LEFT JOIN inventory_units u ON u.organization_id = line.organization_id AND u.id = line.inventory_unit_id
                WHERE tx.organization_id = ? AND tx.warehouse_id = ?
                    AND (tx.transaction_type <> 'RECEIVE' OR u.status IS NULL OR u.status <> 'VOIDED')
                    AND ((tx.transaction_utc >= ? AND tx.transaction_utc <= ?)
                         OR (tx.transaction_utc IS NULL AND tx.transaction_date >= ? AND tx.transaction_date <= ?))
                """, (row, index) -> new DailyReceivingDto(day, zone.getId(),
                row.getLong("unit_count"), row.getBigDecimal("weight"), row.getLong("shipped"),
                row.getLong("moved"), row.getLong("adjusted")), organizationId, warehouseId,
                startUtc, endUtc, day.atStartOfDay(), localNow.toLocalDateTime());
    }

    private DailyReceivingDto companyReceivingToday(long organizationId, LocalDateTime startUtc, LocalDateTime endUtc) {
        // Use UTC reporting days across warehouses. Legacy timestamps are stored in warehouse local time.
        class Totals {
            long received;
            long shipped;
            long moved;
            long adjusted;
            BigDecimal weight = BigDecimal.ZERO;
        }
        var totals = new Totals();
        jdbc.query("""
                SELECT tx.transaction_type, tx.transaction_utc, tx.transaction_date, w.time_zone,
                    COUNT(*) AS units, SUM(line.weight) AS weight
                FROM inventory_transactions tx
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                JOIN inventory_transaction_lines line
                    ON tx.organization_id = line.organization_id AND tx.id = line.transaction_id
                LEFT JOIN inventory_units u ON u.organization_id = line.organization_id AND u.id = line.inventory_unit_id
                WHERE tx.organization_id = ?
                    AND (tx.transaction_type <> 'RECEIVE' OR u.status IS NULL OR u.status <> 'VOIDED')
                    AND (tx.transaction_utc BETWEEN ? AND ?
                         OR (tx.transaction_utc IS NULL AND tx.transaction_date BETWEEN ? AND ?))
                GROUP BY tx.id, tx.transaction_type, tx.transaction_utc, tx.transaction_date, w.time_zone
                """, row -> {
            LocalDateTime utc = row.getObject("transaction_utc", LocalDateTime.class);
            if (utc == null) {
                utc = row.getObject("transaction_date", LocalDateTime.class)
                        .atZone(ZoneId.of(row.getString("time_zone")))
                        .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
                if (utc.isBefore(startUtc) || utc.isAfter(endUtc)) return;
            }
            long units = row.getLong("units");
            switch (row.getString("transaction_type")) {
                case "RECEIVE" -> {
                    totals.received += units;
                    totals.weight = totals.weight.add(row.getBigDecimal("weight"));
                }
                case "SHIP" -> totals.shipped += units;
                case "MOVE" -> totals.moved += units;
                case "ADJUST" -> totals.adjusted += units;
            }
        }, organizationId, startUtc, endUtc, startUtc.minusDays(1), endUtc.plusDays(1));
        return new DailyReceivingDto(startUtc.toLocalDate(), "UTC", totals.received, totals.weight,
                totals.shipped, totals.moved, totals.adjusted);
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