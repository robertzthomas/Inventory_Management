package org.application.service;

import org.application.dto.OnHandReport;
import org.application.dto.WarehouseActivityReport;
import org.application.dto.WarehouseActivityReport.ProductFlow;
import org.application.dto.WarehouseActivityReport.Totals;
import org.application.repo.WarehouseRepository;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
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
            WHERE tx.organization_id = ?
              AND (? IS NULL OR tx.warehouse_id = ?)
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

    public WarehouseActivityReport activity(Long warehouseId, LocalDate weekOf) {
        permissions.requirePermission(Permission.VIEW_ANALYTICS);
        Long organizationId = organizationContext.getCurrentOrganizationId();
        var warehouse = warehouseId == null ? null : warehouses.findByOrganization_IdAndId(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse not found"));
        ZoneId zone = warehouse == null ? ZoneId.of("UTC") : ZoneId.of(warehouse.getTimeZone());
        String reportName = warehouse == null ? "Company-wide" : warehouse.getName();
        Instant now = Instant.now();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (weekOf != null && (weekOf.isAfter(today) || weekOf.getYear() < 1001)) {
            throw new IllegalArgumentException("Choose a valid date on or before today");
        }
        LocalDate first = weekOf == null ? monday.minusWeeks(4)
                : weekOf.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = weekOf == null ? today.plusDays(1) : first.plusWeeks(1);
        Instant endOfPeriod = end.atStartOfDay(zone).toInstant();
        Instant cutoff = endOfPeriod.isBefore(now) ? endOfPeriod.minusNanos(1_000) : now;
        var previousWeekCutoff = now.atZone(zone).minusWeeks(1).toInstant();
        LocalDateTime startUtc = LocalDateTime.ofInstant(first.atStartOfDay(zone).toInstant(), ZoneOffset.UTC);
        LocalDateTime endUtc = LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC);
        Map<LocalDate, Map<String, Long>> days = new LinkedHashMap<>();
        first.datesUntil(end).forEach(date -> days.put(date, new LinkedHashMap<>()));

        // Older transactions store only warehouse-local time. Fetch a wider window
        // for those rows and apply the exact reporting bounds after conversion.
        var legacyStart = first.atStartOfDay();
        var legacyEnd = cutoff.atZone(zone).toLocalDateTime();
        Object[] window = {organizationId, warehouseId, warehouseId, startUtc, endUtc,
                warehouse == null ? legacyStart.minusDays(1) : legacyStart,
                warehouse == null ? legacyEnd.plusDays(1) : legacyEnd};

        jdbc.query("""
                SELECT tx.transaction_type, tx.transaction_utc, tx.transaction_date, w.time_zone
                FROM inventory_transactions tx
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                """ + ACTIVITY_WINDOW, row -> {
            Instant occurred = transactionInstant(row);
            if (occurred.isAfter(cutoff)) return;
            LocalDate date = occurred.atZone(zone).toLocalDate();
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
                SELECT tx.transaction_type, tx.transaction_utc, tx.transaction_date, w.time_zone,
                       COALESCE(line.item_id_snapshot, item.id) AS item_id,
                       COALESCE(line.sku_snapshot, item.sku) AS sku,
                       COALESCE(line.item_name_snapshot, item.name) AS item_name,
                       COALESCE(line.uom_snapshot, item.unit_of_measure) AS uom,
                       line.quantity, line.weight
                FROM inventory_transactions tx
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                JOIN inventory_transaction_lines line
                  ON line.organization_id = tx.organization_id AND line.transaction_id = tx.id
                JOIN inventory_units unit
                  ON unit.organization_id = line.organization_id AND unit.id = line.inventory_unit_id
                JOIN items item
                  ON item.organization_id = unit.organization_id AND item.id = unit.item_id
                """ + ACTIVITY_WINDOW + """
                  AND tx.transaction_type IN ('RECEIVE', 'SHIP')
                  AND (tx.transaction_type <> 'RECEIVE' OR unit.status <> 'VOIDED')
                """, row -> {
            Instant occurred = transactionInstant(row);
            LocalDate date = occurred.atZone(zone).toLocalDate();
            if (occurred.isAfter(cutoff) || !days.containsKey(date)) return;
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

        return new WarehouseActivityReport(reportName, zone.getId(), today,
                days.entrySet().stream().map(entry ->
                        new WarehouseActivityReport.Day(entry.getKey(), entry.getValue(),
                                List.copyOf(productFlows.getOrDefault(entry.getKey(), Map.of()).values())))
                        .toList(), new WarehouseActivityReport.WeekComparison(comparison.current, comparison.previous));
    }

    private Instant transactionInstant(ResultSet row) throws SQLException {
        LocalDateTime utc = row.getObject("transaction_utc", LocalDateTime.class);
        if (utc != null) return utc.toInstant(ZoneOffset.UTC);
        return row.getObject("transaction_date", LocalDateTime.class)
                .atZone(ZoneId.of(row.getString("time_zone"))).toInstant();
    }

    private record FlowKey(long itemId, String direction, String unitOfMeasure) {
    }
}
