package org.application.service;

import org.application.dto.EditInventoryRequest;
import org.application.dto.InventoryEditDto;
import org.application.entity.InventoryAdjustment;
import org.application.entity.InventoryTransaction;
import org.application.entity.InventoryTransactionLine;
import org.application.entity.InventoryUnit;
import org.application.entity.Location;
import org.application.enums.InventoryTransactionType;
import org.application.repo.InventoryAdjustmentRepository;
import org.application.repo.InventoryBalanceRepository;
import org.application.repo.InventoryTransactionLineRepository;
import org.application.repo.InventoryTransactionRepository;
import org.application.repo.InventoryUnitRepository;
import org.application.repo.ItemRepository;
import org.application.repo.LocationRepository;
import org.application.repo.PackagingTypeRepository;
import org.application.repo.UserRepository;
import org.application.repo.WarehouseRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class InventoryEditService {

    private final InventoryUnitRepository units;
    private final WarehouseRepository warehouses;
    private final LocationRepository locations;
    private final ItemRepository items;
    private final PackagingTypeRepository packagingTypes;
    private final InventoryBalanceRepository balances;
    private final InventoryTransactionRepository transactions;
    private final InventoryTransactionLineRepository lines;
    private final InventoryAdjustmentRepository adjustments;
    private final UserRepository users;
    private final OrganizationContext context;
    private final PermissionService permissions;

    public InventoryEditService(
            InventoryUnitRepository units, WarehouseRepository warehouses, LocationRepository locations,
            ItemRepository items, PackagingTypeRepository packagingTypes, InventoryBalanceRepository balances,
            InventoryTransactionRepository transactions, InventoryTransactionLineRepository lines,
            InventoryAdjustmentRepository adjustments, UserRepository users, OrganizationContext context,
            PermissionService permissions) {
        this.units = units;
        this.warehouses = warehouses;
        this.locations = locations;
        this.items = items;
        this.packagingTypes = packagingTypes;
        this.balances = balances;
        this.transactions = transactions;
        this.lines = lines;
        this.adjustments = adjustments;
        this.users = users;
        this.context = context;
        this.permissions = permissions;
    }

    public InventoryEditDto get(long id) {
        long organizationId = requireEdit();
        return toDto(requireAvailable(units.findByOrganization_IdAndId(organizationId, id).orElse(null)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long edit(long id, EditInventoryRequest request) {
        long organizationId = requireEdit();
        long warehouseId = units.findWarehouseId(organizationId, id)
                .orElseThrow(() -> new IllegalArgumentException("Inventory unit not found"));
        var warehouse = warehouses.findLockedByOrganization_IdAndIdAndActiveTrue(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse is unavailable"));
        permissions.requireWarehouseWrite(warehouseId);
        var unit = requireAvailable(units.findLockedByOrganization_IdAndId(organizationId, id).orElse(null));
        InventoryEditDto before = toDto(unit);
        if (!before.updatedAt().equals(request.updatedAt())) {
            throw new IllegalArgumentException("This inventory unit changed. Close and reopen it before editing.");
        }

        boolean moved = !Objects.equals(before.locationId(), request.locationId());
        Location destination = unit.getLocation();
        if (moved) {
            permissions.requirePermission(Permission.MOVE_INVENTORY);
            destination = request.locationId() == null ? null : locations
                    .findByOrganization_IdAndWarehouse_IdAndIdAndActiveTrue(organizationId, warehouseId, request.locationId())
                    .orElseThrow(() -> new IllegalArgumentException("Location is unavailable in this warehouse"));
        }
        if (destination != null && "OUTBOUND_SCAN".equals(destination.getLocationType())) {
            throw new IllegalArgumentException("Use the scanner workflow for outbound staging");
        }
        var item = before.itemId() == request.itemId() ? unit.getItem() : items
                .findLockedByOrganization_IdAndId(organizationId, request.itemId())
                .filter(value -> value.isActive())
                .orElseThrow(() -> new IllegalArgumentException("Product is unavailable"));
        var packaging = before.packagingTypeId() == request.packagingTypeId() ? unit.getPackagingType() : packagingTypes
                .findLockedByOrganization_IdAndId(organizationId, request.packagingTypeId())
                .filter(value -> value.isActive())
                .orElseThrow(() -> new IllegalArgumentException("Packaging type is unavailable"));
        BigDecimal oldNet = before.grossWeight().subtract(before.tareWeight());
        BigDecimal newNet = request.grossWeight().subtract(request.tareWeight());
        if (newNet.signum() <= 0) {
            throw new IllegalArgumentException("Gross weight must be greater than tare weight");
        }

        String number = request.unitNumber().strip();
        String label = request.labelCode().strip();
        if (!before.unitNumber().equalsIgnoreCase(number)
                && units.existsByOrganization_IdAndPalletNumberIgnoreCase(organizationId, number)) {
            throw new IllegalArgumentException("Unit ID already exists");
        }
        if (!before.labelCode().equalsIgnoreCase(label)
                && units.existsByOrganization_IdAndLabelCodeIgnoreCase(organizationId, label)) {
            throw new IllegalArgumentException("Label code already exists");
        }

        List<String> details = new ArrayList<>();
        addChange(details, "Unit ID", before.unitNumber(), number);
        addChange(details, "Label code", before.labelCode(), label);
        if (before.itemId() != request.itemId()) {
            details.add("Product: " + before.item() + " → " + item.getSku() + " — " + item.getName());
        }
        if (before.packagingTypeId() != request.packagingTypeId()) {
            details.add("Packaging: " + before.packagingType() + " → " + packaging.getName());
        }
        if (moved) {
            details.add("Location: " + before.location() + " → " + locationName(destination));
        }

        if (details.isEmpty() && before.grossWeight().compareTo(request.grossWeight()) == 0
                && before.tareWeight().compareTo(request.tareWeight()) == 0
                && before.quantity().compareTo(request.quantity()) == 0 && before.packageCount() == request.packageCount()) {
            throw new IllegalArgumentException("No inventory changes were detected");
        }

        // Remove the old contribution and post the new one within the same transaction.
        if (balances.decrementBalance(organizationId, warehouseId, before.locationId(), before.itemId(),
                before.quantity(), oldNet, 1) != 1) {
            throw new IllegalArgumentException("The inventory balance must be reconciled before editing this unit");
        }
        balances.incrementBalance(organizationId, warehouseId, request.locationId(), item.getId(),
                request.quantity(), newNet, 1);

        Location source = unit.getLocation();
        unit.setPalletNumber(number);
        unit.setLabelCode(label);
        unit.setItem(item);
        unit.setPackagingType(packaging);
        unit.setLocation(destination);
        unit.setGrossWeight(request.grossWeight());
        unit.setTareWeight(request.tareWeight());
        unit.setQuantity(request.quantity());
        unit.setPackageCount(request.packageCount());

        String reason = request.reason().strip();
        var transaction = new InventoryTransaction(unit.getOrganization(), warehouse,
                InventoryTransactionType.ADJUST.name(), users.getReferenceById(context.getCurrentUserId()));
        transaction.setNotes(reason);
        transactions.save(transaction);

        var line = new InventoryTransactionLine(unit.getOrganization(), transaction, unit,
                source, destination, request.quantity(), newNet);
        lines.save(line);

        var audit = new InventoryAdjustment(unit.getOrganization(), line,
                before.grossWeight(), request.grossWeight(), before.tareWeight(), request.tareWeight(),
                before.quantity(), request.quantity(), before.packageCount(), request.packageCount(), reason);
        audit.setEditDetails(details.isEmpty() ? null : String.join("\n", details));
        adjustments.save(audit);
        return unit.getId();
    }

    private long requireEdit() {
        permissions.requirePermission(Permission.ADJUST_INVENTORY);
        return context.getCurrentOrganizationId();
    }

    private InventoryUnit requireAvailable(InventoryUnit unit) {
        if (unit == null || !"AVAILABLE".equals(unit.getStatus())) {
            throw new IllegalArgumentException("Select an available inventory unit");
        }
        return unit;
    }

    private InventoryEditDto toDto(InventoryUnit unit) {
        return new InventoryEditDto(unit.getId(), unit.getUpdatedAt(), unit.getPalletNumber(), unit.getLabelCode(),
                unit.getWarehouse().getId(), unit.getWarehouse().getName(),
                unit.getLocation() == null ? null : unit.getLocation().getId(), locationName(unit.getLocation()),
                unit.getItem().getId(), unit.getItem().getSku() + " — " + unit.getItem().getName(), unit.getPackagingType().getId(),
                unit.getPackagingType().getName(), unit.getGrossWeight(), unit.getTareWeight(),
                unit.getQuantity(), unit.getPackageCount());
    }

    private String locationName(Location location) {
        return location == null ? "Unassigned" : location.getCode() + " — " + location.getName();
    }

    private void addChange(List<String> changes, String field, String before, String after) {
        if (!before.equals(after)) {
            changes.add(field + ": " + before + " → " + after);
        }
    }
}
