package org.application.service;

import org.application.dto.MoveInventoryRequest;
import org.application.dto.ShipInventoryRequest;
import org.application.entity.Location;
import org.application.repo.LocationRepository;
import org.application.repo.WarehouseRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ScannerWorkflowService {
    private final OrganizationContext context;
    private final PermissionService permissions;
    private final WarehouseRepository warehouses;
    private final LocationRepository locations;
    private final InventoryMovementService movement;
    private final InventoryShippingService shipping;
    private final JdbcTemplate jdbc;

    public ScannerWorkflowService(OrganizationContext context, PermissionService permissions,
            WarehouseRepository warehouses, LocationRepository locations,
            InventoryMovementService movement, InventoryShippingService shipping, JdbcTemplate jdbc) {
        this.context = context;
        this.permissions = permissions;
        this.warehouses = warehouses;
        this.locations = locations;
        this.movement = movement;
        this.shipping = shipping;
        this.jdbc = jdbc;
    }

    public Result putAway(long locationId, String labelCode) {
        permissions.requirePermission(Permission.MOVE_INVENTORY);
        long organizationId = context.getCurrentOrganizationId();
        ScannedUnit unit = findUnit(organizationId, labelCode);
        movement.moveInventory(new MoveInventoryRequest(unit.id(), locationId, null, "Scanner inbound put-away"));
        return new Result(null, null, unit.number() + " put away", 1);
    }

    public Result openLoad(long locationId, String requestedLoadId) {
        permissions.requirePermission(Permission.MOVE_INVENTORY);
        permissions.requirePermission(Permission.SHIP_INVENTORY);
        long organizationId = context.getCurrentOrganizationId();
        lockLane(organizationId, locationId);
        Load load;
        if (requestedLoadId != null) {
            load = requireOpenLoad(organizationId, locationId, requestedLoadId);
        } else {
            var loads = openLoads(organizationId, locationId);
            if (loads.size() > 1) {
                throw new IllegalArgumentException("Multiple loads are open. Scan the QR for the specific load.");
            }
            load = loads.isEmpty() ? insertLoad(organizationId, locationId, 1) : loads.getFirst();
        }
        return new Result(load.id(), load.name(), "Outbound load " + load.name() + " selected", 0);
    }

    public Load createLoad(long locationId) {
        requireOutboundPermission();
        long organizationId = context.getCurrentOrganizationId();
        lockLane(organizationId, locationId);
        return insertLoad(organizationId, locationId, renumberStages(organizationId, locationId) + 1);
    }

    // The warehouse lock serializes creation and shipping. Keep legacy named loads separate.
    private int renumberStages(long organizationId, long locationId) {
        var stages = openLoads(organizationId, locationId).stream()
                .filter(load -> load.name().matches("[1-9][0-9]*"))
                .toList();
        // Release conflicting numbers first, including older manually numbered stages out of order.
        for (int i = 0; i < stages.size(); i++) {
            Load stage = stages.get(i);
            if (!stage.name().equals(Integer.toString(i + 1))) {
                renameStage(organizationId, stage.id(), UUID.randomUUID().toString());
            }
        }
        for (int i = 0; i < stages.size(); i++) {
            Load stage = stages.get(i);
            String number = Integer.toString(i + 1);
            if (!stage.name().equals(number)) renameStage(organizationId, stage.id(), number);
        }
        return stages.size();
    }

    private void renameStage(long organizationId, String id, String name) {
        jdbc.update("UPDATE outbound_scan_loads SET load_name = ? WHERE organization_id = ? AND id = ? AND finished_at IS NULL",
                name, organizationId, id);
    }

    private Load insertLoad(long organizationId, long locationId, int number) {
        String name = Integer.toString(number);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO outbound_scan_loads (id, organization_id, location_id, load_name) VALUES (?, ?, ?, ?)
                """, id, organizationId, locationId, name);
        return new Load(id, locationId, name, 0);
    }

    @Transactional(readOnly = true)
    public List<Load> listLoads(long locationId) {
        requireOutboundPermission();
        long organizationId = context.getCurrentOrganizationId();
        requireActiveLane(organizationId, locationId);
        return openLoads(organizationId, locationId);
    }

    @Transactional(readOnly = true)
    public Load loadForLabel(long locationId, String id) {
        requireOutboundPermission();
        long organizationId = context.getCurrentOrganizationId();
        requireActiveLane(organizationId, locationId);
        return requireOpenLoad(organizationId, locationId, id);
    }

    private void requireActiveLane(long organizationId, long locationId) {
        locations.findByOrganization_IdAndId(organizationId, locationId)
                .filter(location -> location.isActive() && location.getWarehouse().isActive()
                        && "OUTBOUND_SCAN".equals(location.getLocationType()))
                .orElseThrow(() -> new IllegalArgumentException("Outbound stage not found"));
    }

    private void requireOutboundPermission() {
        permissions.requirePermission(Permission.MOVE_INVENTORY);
        permissions.requirePermission(Permission.SHIP_INVENTORY);
    }

    private List<Load> openLoads(long organizationId, long locationId) {
        return jdbc.query("""
                SELECT l.id, l.load_name, COUNT(u.id) AS units FROM outbound_scan_loads l
                LEFT JOIN inventory_units u ON u.organization_id = l.organization_id
                    AND u.outbound_load_id = l.id AND u.status = 'STAGED'
                WHERE l.organization_id = ? AND l.location_id = ? AND l.finished_at IS NULL
                GROUP BY l.id, l.load_name, l.opened_at ORDER BY l.opened_at, l.id
                """, (row, index) -> new Load(row.getString("id"), locationId,
                Objects.requireNonNullElse(row.getString("load_name"), "Legacy load"), row.getInt("units")),
                organizationId, locationId);
    }

    public Result stage(long locationId, String loadId, String labelCode) {
        permissions.requirePermission(Permission.MOVE_INVENTORY);
        permissions.requirePermission(Permission.SHIP_INVENTORY);
        long organizationId = context.getCurrentOrganizationId();
        Location lane = lockLane(organizationId, locationId);
        requireOpenLoad(organizationId, locationId, loadId);
        ScannedUnit unit = findUnit(organizationId, labelCode);
        if (Objects.equals(unit.locationId(), locationId)
                && "STAGED".equals(unit.status())) {
            if (!Objects.equals(unit.loadId(), loadId)) {
                throw new IllegalArgumentException("This unit is already assigned to another outbound load");
            }
            return new Result(loadId, lane.getCode(), unit.number() + " already staged", 0);
        }
        return assign(organizationId, lane, loadId, unit);
    }

    public Result stageFromInventory(long locationId, String loadId, long unitId) {
        requireOutboundPermission();
        long organizationId = context.getCurrentOrganizationId();
        Location lane = lockLane(organizationId, locationId);
        requireOpenLoad(organizationId, locationId, loadId);
        ScannedUnit unit = jdbc.query("""
                SELECT id, pallet_number, location_id, status, outbound_load_id FROM inventory_units
                WHERE organization_id = ? AND warehouse_id = ? AND id = ? AND status = 'AVAILABLE'
                """, this::mapUnit, organizationId, lane.getWarehouse().getId(), unitId).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Pallet unavailable in this warehouse"));
        return assign(organizationId, lane, loadId, unit);
    }

    private Result assign(long organizationId, Location lane, String loadId, ScannedUnit unit) {
        long locationId = lane.getId();
        movement.stageInventory(new MoveInventoryRequest(unit.id(), locationId, loadId, "Outbound staging"));
        jdbc.update("UPDATE inventory_units SET outbound_load_id = ? WHERE organization_id = ? AND id = ?",
                loadId, organizationId, unit.id());
        return new Result(loadId, lane.getCode(), unit.number() + " staged", 1);
    }

    private record ReturnPallet(long id, Long originalLocationId) {}

    public Result cancel(long locationId, String loadId, int expectedCount) {
        requireOutboundPermission();
        long organizationId = context.getCurrentOrganizationId();
        Location lane = lockLane(organizationId, locationId);
        requireOpenLoad(organizationId, locationId, loadId);

        // The staging MOVE records the source even when the pallet was unassigned.
        var pallets = jdbc.query("""
                SELECT u.id, line.from_location_id, line.id AS move_id
                FROM inventory_units u
                LEFT JOIN inventory_transaction_lines line ON line.id = (
                    SELECT MAX(m.id) FROM inventory_transaction_lines m
                    JOIN inventory_transactions t ON t.organization_id = m.organization_id AND t.id = m.transaction_id
                    WHERE m.organization_id = u.organization_id AND m.inventory_unit_id = u.id
                      AND m.to_location_id = u.location_id AND t.transaction_type = 'MOVE'
                      AND t.reference_number = u.outbound_load_id AND t.warehouse_id = u.warehouse_id
                )
                WHERE u.organization_id = ? AND u.warehouse_id = ? AND u.location_id = ?
                  AND u.outbound_load_id = ? AND u.status = 'STAGED'
                ORDER BY u.id
                """, (row, index) -> {
            if (row.getObject("move_id") == null) {
                throw new IllegalArgumentException("Original pallet location could not be verified. Stage unchanged.");
            }
            return new ReturnPallet(row.getLong("id"), row.getObject("from_location_id", Long.class));
        }, organizationId, lane.getWarehouse().getId(), locationId, loadId);
        if (pallets.size() != expectedCount) {
            throw new IllegalArgumentException("Pallet count changed. Review the refreshed stage before cancelling.");
        }
        for (var pallet : pallets) {
            movement.restoreStagedInventory(pallet.id(), pallet.originalLocationId(), loadId);
        }
        jdbc.update("""
                UPDATE inventory_units SET outbound_load_id = NULL
                WHERE organization_id = ? AND warehouse_id = ? AND outbound_load_id = ?
                """, organizationId, lane.getWarehouse().getId(), loadId);
        jdbc.update("DELETE FROM outbound_scan_loads WHERE organization_id = ? AND id = ? AND finished_at IS NULL",
                organizationId, loadId);
        renumberStages(organizationId, locationId);
        return new Result(null, lane.getCode(), "Stage cancelled", pallets.size());
    }

    public Result finish(long locationId, String loadId, Integer expectedCount) {
        permissions.requirePermission(Permission.SHIP_INVENTORY);
        long organizationId = context.getCurrentOrganizationId();
        Location lane = lockLane(organizationId, locationId);
        requireOpenLoad(organizationId, locationId, loadId);
        var ids = jdbc.query("""
                SELECT id FROM inventory_units
                WHERE organization_id = ? AND warehouse_id = ? AND location_id = ? AND outbound_load_id = ? AND status = 'STAGED'
                ORDER BY id
                """, (row, index) -> row.getLong(1), organizationId, lane.getWarehouse().getId(), locationId, loadId);
        if (ids.isEmpty()) throw new IllegalArgumentException("There are no units staged for this load");
        if (expectedCount != null && ids.size() != expectedCount) {
            throw new IllegalArgumentException("The pallet count changed. Review the refreshed load before shipping.");
        }
        for (Long id : ids) {
            shipping.shipInLoad(new ShipInventoryRequest(id, loadId, "Scanner outbound load completed"), locationId, loadId);
        }
        jdbc.update("UPDATE outbound_scan_loads SET finished_at = UTC_TIMESTAMP(6) WHERE id = ?", loadId);
        renumberStages(organizationId, locationId);
        return new Result(null, lane.getCode(), ids.size() + " units shipped", ids.size());
    }

    private ScannedUnit findUnit(long organizationId, String labelCode) {
        if (labelCode == null || labelCode.isBlank() || labelCode.length() > 150) {
            throw new IllegalArgumentException("Scan a valid inventory label");
        }
        return jdbc.query("""
                SELECT id, pallet_number, location_id, status, outbound_load_id FROM inventory_units
                WHERE organization_id = ? AND (label_code = ? OR id = (
                    SELECT inventory_unit_id FROM inventory_label_aliases
                    WHERE organization_id = ? AND label_code = ?
                ))
                """, this::mapUnit,
                organizationId, labelCode.strip(), organizationId, labelCode.strip()).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Inventory label not found"));
    }

    private ScannedUnit mapUnit(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new ScannedUnit(row.getLong("id"), row.getString("pallet_number"),
                row.getObject("location_id", Long.class), row.getString("status"), row.getString("outbound_load_id"));
    }

    private Location lockLane(long organizationId, long locationId) {
        // The scalar lookup avoids caching a location before its warehouse lock is held.
        long warehouseId = locations.findWarehouseId(organizationId, locationId)
                .orElseThrow(() -> new IllegalArgumentException("Outbound stage not found"));
        warehouses.findLockedByOrganization_IdAndId(organizationId, warehouseId)
                .filter(warehouse -> warehouse.isActive())
                .orElseThrow(() -> new IllegalArgumentException("Warehouse is unavailable"));
        permissions.requireWarehouseWrite(warehouseId);
        return locations.findByOrganization_IdAndWarehouse_IdAndIdAndActiveTrue(organizationId, warehouseId, locationId)
                .filter(location -> "OUTBOUND_SCAN".equals(location.getLocationType()))
                .orElseThrow(() -> new IllegalArgumentException("Outbound stage not found"));
    }

    private Load requireOpenLoad(long organizationId, long locationId, String loadId) {
        return jdbc.query("""
                SELECT id, load_name FROM outbound_scan_loads
                WHERE id = ? AND organization_id = ? AND location_id = ? AND finished_at IS NULL
                """, (row, index) -> new Load(row.getString("id"), locationId,
                Objects.requireNonNullElse(row.getString("load_name"), "Legacy load"), 0),
                loadId, organizationId, locationId).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Load is closed or unavailable. Select an open load."));
    }

    private record ScannedUnit(long id, String number, Long locationId, String status, String loadId) {}

    public record Load(String id, long locationId, String name, int units) {}
    public record Result(String loadId, String location, String message, int units) {}
}
