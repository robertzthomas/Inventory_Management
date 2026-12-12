package org.application.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.application.dto.BulkInventoryRequest;
import org.application.dto.MoveInventoryRequest;
import org.application.dto.ShipInventoryRequest;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import java.util.UUID;

@Service
@Validated
public class BulkInventoryService {

    private final InventoryMovementService movement;
    private final InventoryShippingService shipping;
    private final PermissionService permissions;

    public BulkInventoryService(
            InventoryMovementService movement, InventoryShippingService shipping,
            PermissionService permissions) {
        this.movement = movement;
        this.shipping = shipping;
        this.permissions = permissions;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int execute(@NotNull @Valid BulkInventoryRequest request) {
        BulkInventoryRequest.Action action = request.action();
        permissions.requirePermission(action == BulkInventoryRequest.Action.MOVE
                ? Permission.MOVE_INVENTORY : Permission.SHIP_INVENTORY);
        List<Long> ids = request.inventoryUnitIds().stream().distinct().sorted().toList();
        if (ids.size() != request.inventoryUnitIds().size()) {
            throw new IllegalArgumentException("Each inventory unit can only be selected once");
        }
        if ((action == BulkInventoryRequest.Action.MOVE) != (request.destinationLocationId() != null)) {
            throw new IllegalArgumentException("A destination is required only for a move");
        }

        String shipmentId = action == BulkInventoryRequest.Action.SHIP ? UUID.randomUUID().toString() : null;
        for (Long id : ids) {
            try {
                switch (action) {
                    case MOVE -> movement.moveInventory(new MoveInventoryRequest(
                            id, request.destinationLocationId(), request.referenceNumber(), request.notes()));
                    case SHIP -> shipping.shipInLoad(new ShipInventoryRequest(
                            id, request.referenceNumber(), request.notes()), null, shipmentId);
                }
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(exception.getMessage() + ". The batch was rolled back.", exception);
            }
        }
        return ids.size();
    }
}
