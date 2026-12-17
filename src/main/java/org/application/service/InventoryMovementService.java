package org.application.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.application.dto.MoveInventoryRequest;
import org.application.entity.*;
import org.application.enums.InventoryTransactionType;
import org.application.repo.*;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

@Service
@Validated
@Transactional(isolation = Isolation.READ_COMMITTED)
public class InventoryMovementService {

    private final InventoryUnitRepository inventoryUnitRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final InventoryTransactionLineRepository inventoryTransactionLineRepository;

    private final WarehouseRepository warehouseRepository;
    private final LocationRepository locationRepository;
    private final UserRepository userRepository;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public InventoryMovementService(
            InventoryUnitRepository inventoryUnitRepository,
            InventoryBalanceRepository inventoryBalanceRepository,
            InventoryTransactionRepository inventoryTransactionRepository,
            InventoryTransactionLineRepository inventoryTransactionLineRepository,
            WarehouseRepository warehouseRepository,
            LocationRepository locationRepository,
            UserRepository userRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService) {

        this.inventoryUnitRepository = inventoryUnitRepository;
        this.inventoryBalanceRepository = inventoryBalanceRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.inventoryTransactionLineRepository = inventoryTransactionLineRepository;

        this.warehouseRepository = warehouseRepository;
        this.locationRepository = locationRepository;
        this.userRepository = userRepository;

        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
    }

    public Long moveInventory(
            @NotNull @Valid MoveInventoryRequest request) {
        return move(request, Movement.NORMAL);
    }

    public Long stageInventory(@NotNull @Valid MoveInventoryRequest request) {
        return move(request, Movement.STAGE);
    }

    private enum Movement { NORMAL, STAGE, RESTORE }

    void restoreStagedInventory(long id, Long originalLocationId, String loadId) {
        // A pallet may have been unassigned before staging.
        move(new MoveInventoryRequest(id, originalLocationId, loadId, "Outbound stage cancelled"), Movement.RESTORE);
    }

    private Long move(MoveInventoryRequest request, Movement movement) {
        boolean stage = movement == Movement.STAGE;
        boolean restore = movement == Movement.RESTORE;

        // Authorization and authenticated organization context

        permissionService.requirePermission(
                Permission.MOVE_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        Long userId =
                organizationContext.getCurrentUserId();

        User performedBy = userRepository.findById(userId)
                .filter(User::isEnabled)
                .orElseThrow(() ->
                        new AccessDeniedException("User is not active")
                );

        // Take the warehouse lock first so a location cannot be disabled
        // while a pallet is moving into it.
        Long warehouseId = inventoryUnitRepository
                .findWarehouseId(organizationId, request.inventoryUnitId())
                .orElseThrow(() -> new IllegalArgumentException("Invalid inventory unit"));
        Warehouse warehouse = warehouseRepository
                .findLockedByOrganization_IdAndIdAndActiveTrue(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Inventory belongs to an inactive warehouse"));
        permissionService.requireWarehouseWrite(warehouseId);

        // Retrieve and lock the inventory unit

        InventoryUnit inventoryUnit = inventoryUnitRepository
                .findLockedByOrganization_IdAndId(
                        organizationId,
                        request.inventoryUnitId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException("Invalid inventory unit")
                );

        // Validate inventory status

        if (restore && !"STAGED".equals(inventoryUnit.getStatus())) {
            throw new IllegalArgumentException("Pallet is no longer staged");
        }
        if (!restore && !"AVAILABLE".equals(inventoryUnit.getStatus())) {

            throw new IllegalArgumentException(
                    "Only available inventory can be moved"
            );
        }

        Organization organization = inventoryUnit.getOrganization();
        Item item = inventoryUnit.getItem();

        // Retrieve the current location

        Location sourceLocation = inventoryUnit.getLocation();

        Long sourceLocationId = sourceLocation != null
                ? sourceLocation.getId()
                : null;

        // Validate the destination within the same warehouse

        Location destinationLocation = restore && request.destinationLocationId() == null ? null : locationRepository
                .findByOrganization_IdAndWarehouse_IdAndIdAndActiveTrue(
                        organizationId,
                        warehouse.getId(),
                        request.destinationLocationId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                restore ? "Original location unavailable. Reactivate it before cancelling." : "Invalid destination location"
                        )
                );

        if (destinationLocation != null && stage != "OUTBOUND_SCAN".equals(destinationLocation.getLocationType())) {
            throw new IllegalArgumentException("Use the scanner workflow for outbound staging");
        }

        // Prevent movement to the current location

        if (java.util.Objects.equals(request.destinationLocationId(), sourceLocationId)) {

            throw new IllegalArgumentException(
                    "Inventory is already at the destination location"
            );
        }

        // Retrieve existing inventory values

        BigDecimal quantity = inventoryUnit.getQuantity();
        BigDecimal netWeight = inventoryUnit.getNetWeight();

        if (quantity == null
                || netWeight == null
                || quantity.signum() < 0
                || netWeight.signum() < 0) {

            throw new IllegalStateException(
                    "Inventory unit contains invalid balance values"
            );
        }

        // Normalize optional request values

        String referenceNumber =
                normalizeOptionalText(request.referenceNumber());

        String notes =
                normalizeOptionalText(request.notes());

        // 1. Atomically decrement the source inventory balance

        int affectedRows = inventoryBalanceRepository.decrementBalance(
                organizationId,
                warehouse.getId(),
                sourceLocationId,
                item.getId(),
                quantity,
                netWeight,
                1
        );

        if (affectedRows != 1) {

            throw new IllegalArgumentException(
                    "Unable to move inventory due to an inconsistent "
                            + "or insufficient source balance"
            );
        }

        // 2. Atomically increment the destination inventory balance

        inventoryBalanceRepository.incrementBalance(
                organizationId,
                warehouse.getId(),
                request.destinationLocationId(),
                item.getId(),
                quantity,
                netWeight,
                1
        );

        // 3. Update the inventory unit location

        inventoryUnit.setLocation(destinationLocation);
        if (stage) inventoryUnit.setStatus("STAGED");
        if (restore) inventoryUnit.setStatus("AVAILABLE");

        inventoryUnitRepository.save(inventoryUnit);

        // 4. Create and persist the transaction header

        InventoryTransaction transaction = new InventoryTransaction(
                organization,
                warehouse,
                InventoryTransactionType.MOVE.name(),
                performedBy
        );

        transaction.setReferenceNumber(referenceNumber);
        transaction.setNotes(notes);

        inventoryTransactionRepository.save(transaction);

        // 5. Create and persist the transaction line

        InventoryTransactionLine transactionLine =
                new InventoryTransactionLine(
                        organization,
                        transaction,
                        inventoryUnit,
                        sourceLocation,
                        destinationLocation,
                        quantity,
                        netWeight
                );

        inventoryTransactionLineRepository.save(transactionLine);

        return inventoryUnit.getId();
    }

    private String normalizeOptionalText(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.strip();
    }
}