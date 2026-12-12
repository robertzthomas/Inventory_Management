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
        Location lane = lockLane(organizationId, locationId);
        if (requestedLoadId != null) {
            Load load = requireOpenLoad(organizationId, locationId, requestedLoadId);
            return new Result(load.id(), load.name(), "Outbound load " + load.name() + " selected", 0);
        }
        String loadId = jdbc.query("""
                SELECT id FROM outbound_scan_loads
                WHERE organization_id = ? AND location_id = ? AND finished_at IS NULL AND load_name IS NULL
                """, (row, index) -> row.getString(1), organizationId, locationId)
                .stream().findFirst().orElseGet(() -> {
                    String id = UUID.randomUUID().toString();
                    jdbc.update("INSERT INTO outbound_scan_loads (id, organization_id, location_id) VALUES (?, ?, ?)",
                            id, organizationId, locationId);
                    return id;
                });
        return new Result(loadId, lane.getCode(), "Outbound load open", 0);
    }

    public Load createLoad(long locationId, String name) {
        requireOutboundPermission();
        long organizationId = context.getCurrentOrganizationId();
        lockLane(organizationId, locationId);
        String cleanName = name.strip();
        if (cleanName.isEmpty() || cleanName.length() > 80) {
            throw new IllegalArgumentException("Enter a load name of up to 80 characters");
        }
        if (openLoads(organizationId, locationId).stream().anyMatch(load -> cleanName.equalsIgnoreCase(load.name()))) {
            throw new IllegalArgumentException("An open load already uses this name");
        }
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO outbound_scan_loads (id, organization_id, location_id, load_name) VALUES (?, ?, ?, ?)
                """, id, organizationId, locationId, cleanName);
        return new Load(id, locationId, cleanName, 0);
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
        movement.stageInventory(new MoveInventoryRequest(unit.id(), locationId, loadId, "Scanner outbound staging"));
        jdbc.update("UPDATE inventory_units SET outbound_load_id = ? WHERE organization_id = ? AND id = ?",
                loadId, organizationId, unit.id());
        return new Result(loadId, lane.getCode(), unit.number() + " staged", 1);
    }

    public Result finish(long locationId, String loadId) {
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
        for (Long id : ids) {
            shipping.shipInLoad(new ShipInventoryRequest(id, loadId, "Scanner outbound load completed"), locationId, loadId);
        }
        jdbc.update("UPDATE outbound_scan_loads SET finished_at = UTC_TIMESTAMP(6) WHERE id = ?", loadId);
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
                """, (row, index) -> new ScannedUnit(row.getLong("id"), row.getString("pallet_number"),
                        row.getObject("location_id", Long.class), row.getString("status"), row.getString("outbound_load_id")),
                organizationId, labelCode.strip(), organizationId, labelCode.strip()).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Inventory label not found"));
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
