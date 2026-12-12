package org.application.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.application.dto.ShipInventoryRequest;
import org.application.entity.*;
import org.application.enums.InventoryTransactionType;
import org.application.repo.*;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.util.Objects;

@Service
@Validated
@Transactional
public class InventoryShippingService {

    private final InventoryUnitRepository inventoryUnitRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final InventoryTransactionLineRepository inventoryTransactionLineRepository;

    private final UserRepository userRepository;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public InventoryShippingService(
            InventoryUnitRepository inventoryUnitRepository,
            InventoryBalanceRepository inventoryBalanceRepository,
            InventoryTransactionRepository inventoryTransactionRepository,
            InventoryTransactionLineRepository inventoryTransactionLineRepository,
            UserRepository userRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService) {

        this.inventoryUnitRepository = inventoryUnitRepository;
        this.inventoryBalanceRepository = inventoryBalanceRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.inventoryTransactionLineRepository = inventoryTransactionLineRepository;

        this.userRepository = userRepository;

        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
    }

    public Long shipInventory(
            @NotNull @Valid ShipInventoryRequest request) {
        return ship(request, null, null);
    }

    public Long shipInLoad(@NotNull @Valid ShipInventoryRequest request, Long stageLocationId,
                           @NotNull String shipmentId) {
        return ship(request, stageLocationId, shipmentId);
    }

    private Long ship(ShipInventoryRequest request, Long stageLocationId, String shipmentId) {

        // Authorization and authenticated organization context

        permissionService.requirePermission(
                Permission.SHIP_INVENTORY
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

        // Retrieve and lock the inventory unit

        InventoryUnit inventoryUnit = inventoryUnitRepository
                .findLockedByOrganization_IdAndId(
                        organizationId,
                        request.inventoryUnitId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException("Invalid inventory unit")
                );
        permissionService.requireWarehouseWrite(inventoryUnit.getWarehouse().getId());

        // Prevent duplicate shipments

        if ("SHIPPED".equals(inventoryUnit.getStatus())) {

            throw new IllegalArgumentException(
                    "Inventory has already been shipped"
            );
        }

        // Validate inventory status

        if (!(stageLocationId == null ? "AVAILABLE" : "STAGED").equals(inventoryUnit.getStatus())) {

            throw new IllegalArgumentException(
                    "Only available inventory can be shipped"
            );
        }

        Organization organization = inventoryUnit.getOrganization();
        Warehouse warehouse = inventoryUnit.getWarehouse();
        Item item = inventoryUnit.getItem();

        // Validate warehouse status

        if (!warehouse.isActive()) {

            throw new IllegalArgumentException(
                    "Inventory belongs to an inactive warehouse"
            );
        }

        // Capture the original warehouse location

        Location sourceLocation = inventoryUnit.getLocation();

        Long sourceLocationId = sourceLocation != null
                ? sourceLocation.getId()
                : null;

        if (stageLocationId != null && !Objects.equals(stageLocationId, sourceLocationId)) {
            throw new IllegalArgumentException("Inventory is no longer in this outbound staging location");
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
                    "Unable to ship inventory due to an inconsistent "
                            + "or insufficient source balance"
            );
        }

        // 2. Mark the inventory unit as shipped

        inventoryUnit.setStatus("SHIPPED");
        inventoryUnit.setLocation(null);

        inventoryUnitRepository.save(inventoryUnit);

        // 3. Create and persist the shipping transaction

        InventoryTransaction transaction = new InventoryTransaction(
                organization,
                warehouse,
                InventoryTransactionType.SHIP.name(),
                performedBy
        );

        transaction.setReferenceNumber(referenceNumber);
        transaction.setShipmentId(shipmentId);
        transaction.setNotes(notes);

        inventoryTransactionRepository.save(transaction);

        // 4. Create and persist the shipping transaction line

        InventoryTransactionLine transactionLine =
                new InventoryTransactionLine(
                        organization,
                        transaction,
                        inventoryUnit,
                        sourceLocation,
                        null,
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