package org.application.service;

import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class ShipmentHistoryService {
    private static final String SHIPMENT_LINES = """
            JOIN inventory_transaction_lines line
                ON line.organization_id = tx.organization_id AND line.transaction_id = tx.id
            JOIN inventory_units unit
                ON unit.organization_id = line.organization_id AND unit.id = line.inventory_unit_id
            JOIN items item ON item.organization_id = unit.organization_id AND item.id = unit.item_id
            LEFT JOIN locations source ON source.organization_id = line.organization_id AND source.id = line.from_location_id
            """;

    private final JdbcTemplate jdbc;
    private final OrganizationContext context;
    private final PermissionService permissions;

    public ShipmentHistoryService(JdbcTemplate jdbc, OrganizationContext context, PermissionService permissions) {
        this.jdbc = jdbc;
        this.context = context;
        this.permissions = permissions;
    }

    public record Stage(String id, String name, long locationId, long warehouseId,
                        String location, String warehouse, List<StagePallet> pallets) {}

    public record StagePallet(String number, String product, BigDecimal gross, BigDecimal net) {}

    public List<Stage> stages(Long warehouseId) {
        var stages = new java.util.LinkedHashMap<String, Stage>();
        jdbc.query("""
                SELECT l.id, l.load_name, loc.id AS location_id, loc.code, w.id AS warehouse_id,
                       w.name AS warehouse, u.pallet_number, i.name AS product, u.gross_weight, u.net_weight
                FROM outbound_scan_loads l
                JOIN locations loc ON loc.organization_id = l.organization_id AND loc.id = l.location_id
                JOIN warehouses w ON w.organization_id = loc.organization_id AND w.id = loc.warehouse_id
                LEFT JOIN inventory_units u ON u.organization_id = l.organization_id AND u.outbound_load_id = l.id
                    AND u.location_id = loc.id AND u.warehouse_id = w.id AND u.status = 'STAGED'
                LEFT JOIN items i ON i.organization_id = u.organization_id AND i.id = u.item_id
                WHERE l.organization_id = ? AND l.finished_at IS NULL AND (? IS NULL OR w.id = ?)
                ORDER BY w.name, loc.code, l.opened_at, l.id, u.pallet_number
                """, row -> {
            String id = row.getString("id");
            if (!stages.containsKey(id)) {
                stages.put(id, new Stage(id, row.getString("load_name"), row.getLong("location_id"),
                        row.getLong("warehouse_id"), row.getString("code"), row.getString("warehouse"),
                        new java.util.ArrayList<>()));
            }
            if (row.getString("pallet_number") != null) {
                stages.get(id).pallets().add(new StagePallet(row.getString("pallet_number"),
                        row.getString("product"), row.getBigDecimal("gross_weight"), row.getBigDecimal("net_weight")));
            }
        }, organization(), warehouseId, warehouseId);
        return List.copyOf(stages.values());
    }

    public List<Shipment> recent(Long warehouseId) {
        return jdbc.query("""
                WITH recent AS (
                    SELECT shipment_id, warehouse_id, MIN(id) AS first_id, MAX(id) AS last_id
                    FROM inventory_transactions
                    WHERE organization_id = ? AND (? IS NULL OR warehouse_id = ?)
                        AND shipment_id IS NOT NULL AND transaction_type = 'SHIP'
                    GROUP BY shipment_id, warehouse_id ORDER BY last_id DESC LIMIT 20
                )
                SELECT recent.shipment_id, recent.warehouse_id, warehouse.name AS warehouse_name,
                    latest.transaction_date AS shipped_at,
                    load_record.load_name,
                    CASE WHEN load_record.id IS NULL THEN latest.reference_number END AS shipping_reference,
                    recent.first_id,
                    COUNT(line.id) AS units, SUM(line.weight) AS total_weight,
                    CASE WHEN COUNT(DISTINCT COALESCE(line.item_id_snapshot, item.id)) > 1 THEN 'Multiple'
                        ELSE MAX(COALESCE(line.item_name_snapshot, item.name)) END AS product,
                    CASE WHEN COUNT(DISTINCT COALESCE(source.code, '')) > 1 THEN 'Multiple locations'
                        ELSE MAX(source.code) END AS shipped_from
                FROM recent
                JOIN inventory_transactions latest ON latest.id = recent.last_id
                JOIN warehouses warehouse ON warehouse.organization_id = latest.organization_id
                    AND warehouse.id = recent.warehouse_id
                JOIN inventory_transactions tx ON tx.organization_id = latest.organization_id
                    AND tx.shipment_id = recent.shipment_id AND tx.warehouse_id = recent.warehouse_id
                    AND tx.transaction_type = 'SHIP'
                LEFT JOIN outbound_scan_loads load_record ON load_record.organization_id = latest.organization_id
                    AND load_record.id = recent.shipment_id
                """ + SHIPMENT_LINES + """
                GROUP BY recent.shipment_id, recent.warehouse_id, recent.first_id, recent.last_id,
                    warehouse.name, latest.transaction_date, load_record.id, load_record.load_name, latest.reference_number
                ORDER BY recent.last_id DESC
                """, (row, index) -> {
            String reference = row.getString("shipping_reference");
            return new Shipment(row.getString("shipment_id"), row.getLong("warehouse_id"),
                    reference == null ? "SHP-" + row.getLong("first_id") : reference,
                    row.getString("load_name"), row.getString("warehouse_name"), row.getString("shipped_from"),
                    row.getObject("shipped_at", LocalDateTime.class), row.getString("product"),
                    row.getLong("units"), row.getBigDecimal("total_weight"));
        }, organization(), warehouseId, warehouseId);
    }

    public List<Pallet> pallets(long warehouseId, String shipmentId) {
        return jdbc.query("""
                SELECT COALESCE(line.unit_number_snapshot, unit.pallet_number) AS pallet,
                    COALESCE(line.item_name_snapshot, item.name) AS product,
                    COALESCE(line.sku_snapshot, item.sku) AS sku,
                    COALESCE(line.uom_snapshot, item.unit_of_measure) AS uom,
                    source.code AS shipped_from, tx.transaction_date AS shipped_at, line.quantity, line.weight
                FROM inventory_transactions tx
                """ + SHIPMENT_LINES + """
                WHERE tx.organization_id = ? AND tx.warehouse_id = ?
                    AND tx.shipment_id = ? AND tx.transaction_type = 'SHIP'
                ORDER BY line.id
                """, (row, index) -> new Pallet(row.getString("pallet"), row.getString("product"),
                row.getString("sku"), row.getString("uom"), row.getString("shipped_from"),
                row.getObject("shipped_at", LocalDateTime.class), row.getBigDecimal("quantity"),
                row.getBigDecimal("weight")), organization(), warehouseId, shipmentId);
    }

    private long organization() {
        permissions.requirePermission(Permission.VIEW_INVENTORY);
        return context.getCurrentOrganizationId();
    }

    public record Shipment(String id, long warehouseId, String shippingNumber, String loadName,
                           String warehouse, String shippedFrom, LocalDateTime shippedAt, String product,
                           long palletCount, BigDecimal totalWeight) {}

    public record Pallet(String palletNumber, String product, String sku, String unitOfMeasure,
                         String shippedFrom, LocalDateTime shippedAt, BigDecimal quantity, BigDecimal weight) {}
}
