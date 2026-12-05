package org.application.service;

import org.application.dto.OnHandReport;
import org.application.dto.WarehouseActivityReport;
import org.application.dto.WarehouseActivityReport.ProductFlow;
import org.application.dto.WarehouseActivityReport.Totals;
import org.application.repo.WarehouseRepository;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.application.repo.InventoryBalanceRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class InventoryAnalyticsService {

    private static final String ACTIVITY_WINDOW = """
            WHERE tx.organization_id = ? AND tx.warehouse_id = ?
              AND ((tx.transaction_utc >= ? AND tx.transaction_utc <= ?)
                OR (tx.transaction_utc IS NULL AND tx.transaction_date >= ? AND tx.transaction_date <= ?))
            """;

    private final InventoryBalanceRepository balances;
    private final WarehouseRepository warehouses;
    private final JdbcTemplate jdbc;
    private final OrganizationContext organizationContext;
    private final PermissionService permissions;

    public InventoryAnalyticsService(
            InventoryBalanceRepository balances, WarehouseRepository warehouses, JdbcTemplate jdbc,
            OrganizationContext organizationContext,
            PermissionService permissions) {
        this.balances = balances;
        this.warehouses = warehouses;
        this.jdbc = jdbc;
        this.organizationContext = organizationContext;
        this.permissions = permissions;
    }

    public OnHandReport onHand(Long warehouseId, Long locationId, String product, int page, int size) {
        permissions.requirePermission(Permission.VIEW_ANALYTICS);
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Page must be nonnegative and page size must be between 1 and 100");
        }
        if ((warehouseId != null && warehouseId < 1) || (locationId != null && locationId < 0)) {
            throw new IllegalArgumentException("Invalid warehouse or location");
        }
        String search = product == null || product.isBlank()
                ? null : product.strip().toLowerCase(Locale.ROOT);
        if (search != null && search.length() > 150) {
            throw new IllegalArgumentException("Product search cannot exceed 150 characters");
        }
        var result = balances.findOnHand(organizationContext.getCurrentOrganizationId(),
                warehouseId, locationId, search, PageRequest.of(page, size));
        return new OnHandReport(result.getContent(), page, result.getTotalPages(), result.getTotalElements());
    }

    public WarehouseActivityReport activity(long warehouseId) {
        permissions.requirePermission(Permission.VIEW_ANALYTICS);
        Long organizationId = organizationContext.getCurrentOrganizationId();
        var warehouse = warehouses.findByOrganization_IdAndId(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse not found"));
        ZoneId zone = ZoneId.of(warehouse.getTimeZone());
        Instant now = Instant.now();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate first = monday.minusWeeks(4);
        var previousWeekCutoff = now.atZone(zone).minusWeeks(1).toInstant();
        LocalDateTime startUtc = LocalDateTime.ofInstant(first.atStartOfDay(zone).toInstant(), ZoneOffset.UTC);
        LocalDateTime endUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        Map<LocalDate, Map<String, Long>> days = new LinkedHashMap<>();
        first.datesUntil(today.plusDays(1)).forEach(date -> days.put(date, new LinkedHashMap<>()));

        Object[] window = {organizationId, warehouseId, startUtc, endUtc,
                first.atStartOfDay(), now.atZone(zone).toLocalDateTime()};

        jdbc.query("""
                SELECT tx.transaction_type, tx.transaction_utc, tx.transaction_date
                FROM inventory_transactions tx
                """ + ACTIVITY_WINDOW, row -> {
            LocalDate date = reportingDate(
                    row.getObject("transaction_utc", LocalDateTime.class),
                    row.getObject("transaction_date", LocalDateTime.class), zone);
            Map<String, Long> counts = days.get(date);
            if (counts != null) {
                counts.merge(row.getString("transaction_type"), 1L, Long::sum);
            }
        }, window);

        class Comparisons {
            Totals current = new Totals(0, 0);
            Totals previous = new Totals(0, 0);
        }
        var comparison = new Comparisons();
        Map<LocalDate, Map<FlowKey, ProductFlow>> productFlows = new LinkedHashMap<>();
        jdbc.query("""
                SELECT tx.transaction_type, tx.transaction_utc, tx.transaction_date,
                       COALESCE(line.item_id_snapshot, item.id) AS item_id,
                       COALESCE(line.sku_snapshot, item.sku) AS sku,
                       COALESCE(line.item_name_snapshot, item.name) AS item_name,
                       COALESCE(line.uom_snapshot, item.unit_of_measure) AS uom,
                       line.quantity, line.weight
                FROM inventory_transactions tx
                JOIN inventory_transaction_lines line
                  ON line.organization_id = tx.organization_id AND line.transaction_id = tx.id
                JOIN inventory_units unit
                  ON unit.organization_id = line.organization_id AND unit.id = line.inventory_unit_id
                JOIN items item
                  ON item.organization_id = unit.organization_id AND item.id = unit.item_id
                """ + ACTIVITY_WINDOW + """
                  AND tx.transaction_type IN ('RECEIVE', 'SHIP')
                """, row -> {
            LocalDateTime utc = row.getObject("transaction_utc", LocalDateTime.class);
            LocalDateTime recorded = row.getObject("transaction_date", LocalDateTime.class);
            Instant occurred = utc == null ? recorded.atZone(zone).toInstant() : utc.toInstant(ZoneOffset.UTC);
            LocalDate date = reportingDate(utc, recorded, zone);
            String direction = "RECEIVE".equals(row.getString("transaction_type")) ? "INBOUND" : "OUTBOUND";
            if (!date.isBefore(monday)) comparison.current = comparison.current.add(direction);
            else if (!date.isBefore(monday.minusWeeks(1)) && !occurred.isAfter(previousWeekCutoff)) {
                comparison.previous = comparison.previous.add(direction);
            }
            ProductFlow flow = new ProductFlow(row.getLong("item_id"), row.getString("sku"),
                    row.getString("item_name"), row.getString("uom"), direction,
                    row.getBigDecimal("quantity"), row.getBigDecimal("weight"), 1);
            productFlows.computeIfAbsent(date, ignored -> new LinkedHashMap<>())
                    .merge(new FlowKey(flow.itemId(), direction, flow.unitOfMeasure()), flow,
                            ProductFlow::plus);
        }, window);

        return new WarehouseActivityReport(warehouse.getName(), zone.getId(), today,
                days.entrySet().stream().map(entry ->
                        new WarehouseActivityReport.Day(entry.getKey(), entry.getValue(),
                                List.copyOf(productFlows.getOrDefault(entry.getKey(), Map.of()).values())))
                        .toList(), new WarehouseActivityReport.WeekComparison(comparison.current, comparison.previous));
    }

    private LocalDate reportingDate(LocalDateTime utc, LocalDateTime legacy, ZoneId zone) {
        return utc == null ? legacy.toLocalDate()
                : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDate();
    }

    private record FlowKey(long itemId, String direction, String unitOfMeasure) {
    }
}
