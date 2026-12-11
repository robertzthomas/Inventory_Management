package org.application.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.application.dto.AdjustInventoryRequest;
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

@Service
@Validated
@Transactional
public class InventoryAdjustmentService {

    private final InventoryUnitRepository inventoryUnitRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final InventoryTransactionLineRepository inventoryTransactionLineRepository;
    private final InventoryAdjustmentRepository inventoryAdjustmentRepository;

    private final UserRepository userRepository;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public InventoryAdjustmentService(
            InventoryUnitRepository inventoryUnitRepository,
            InventoryBalanceRepository inventoryBalanceRepository,
            InventoryTransactionRepository inventoryTransactionRepository,
            InventoryTransactionLineRepository inventoryTransactionLineRepository,
            InventoryAdjustmentRepository inventoryAdjustmentRepository,
            UserRepository userRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService) {

        this.inventoryUnitRepository = inventoryUnitRepository;
        this.inventoryBalanceRepository = inventoryBalanceRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.inventoryTransactionLineRepository = inventoryTransactionLineRepository;
        this.inventoryAdjustmentRepository = inventoryAdjustmentRepository;

        this.userRepository = userRepository;

        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
    }

    public Long adjustInventory(
            @NotNull @Valid AdjustInventoryRequest request) {

        // Authorization and authenticated organization context

        permissionService.requirePermission(
                Permission.ADJUST_INVENTORY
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

        // Validate inventory status

        if (!"AVAILABLE".equals(inventoryUnit.getStatus())) {

            throw new IllegalArgumentException(
                    "Only available inventory can be adjusted"
            );
        }

        Organization organization = inventoryUnit.getOrganization();
        Warehouse warehouse = inventoryUnit.getWarehouse();
        Location location = inventoryUnit.getLocation();
        Item item = inventoryUnit.getItem();

        if (!warehouse.isActive()) {

            throw new IllegalArgumentException(
                    "Inventory belongs to an inactive warehouse"
            );
        }

        Long locationId = location != null
                ? location.getId()
                : null;

        // Capture original inventory values

        BigDecimal previousGrossWeight =
                inventoryUnit.getGrossWeight();

        BigDecimal previousTareWeight =
                inventoryUnit.getTareWeight();

        BigDecimal previousQuantity =
                inventoryUnit.getQuantity();

        Integer previousPackageCount =
                inventoryUnit.getPackageCount();

        BigDecimal previousNetWeight =
                previousGrossWeight.subtract(previousTareWeight);

        // Retrieve corrected inventory values

        BigDecimal newGrossWeight = request.grossWeight();
        BigDecimal newTareWeight = request.tareWeight();
        BigDecimal newQuantity = request.quantity();
        Integer newPackageCount = request.packageCount();

        BigDecimal newNetWeight =
                newGrossWeight.subtract(newTareWeight);

        // Reject requests that do not change inventory

        boolean grossWeightChanged =
                previousGrossWeight.compareTo(newGrossWeight) != 0;

        boolean tareWeightChanged =
                previousTareWeight.compareTo(newTareWeight) != 0;

        boolean quantityChanged =
                previousQuantity.compareTo(newQuantity) != 0;

        boolean packageCountChanged =
                !previousPackageCount.equals(newPackageCount);

        if (!grossWeightChanged
                && !tareWeightChanged
                && !quantityChanged
                && !packageCountChanged) {

            throw new IllegalArgumentException(
                    "No inventory changes were detected"
            );
        }

        // Calculate signed inventory balance changes

        BigDecimal weightChange =
                newNetWeight.subtract(previousNetWeight);

        BigDecimal quantityChange =
                newQuantity.subtract(previousQuantity);

        // Normalize request values

        String referenceNumber =
                normalizeOptionalText(request.referenceNumber());

        String reason = request.reason().strip();

        // 1. Atomically adjust inventory balances

        if (weightChange.signum() != 0
                || quantityChange.signum() != 0) {

            int affectedRows = inventoryBalanceRepository.adjustBalance(
                    organizationId,
                    warehouse.getId(),
                    locationId,
                    item.getId(),
                    quantityChange,
                    weightChange
            );

            if (affectedRows != 1) {

                throw new IllegalArgumentException(
                        "Unable to adjust inventory due to an inconsistent "
                                + "or insufficient inventory balance"
                );
            }
        }

        // 2. Update the inventory unit

        inventoryUnit.setGrossWeight(newGrossWeight);
        inventoryUnit.setTareWeight(newTareWeight);
        inventoryUnit.setQuantity(newQuantity);
        inventoryUnit.setPackageCount(newPackageCount);

        inventoryUnitRepository.save(inventoryUnit);

        // 3. Create and persist the adjustment transaction

        InventoryTransaction transaction = new InventoryTransaction(
                organization,
                warehouse,
                InventoryTransactionType.ADJUST.name(),
                performedBy
        );

        transaction.setReferenceNumber(referenceNumber);
        transaction.setNotes(reason);

        inventoryTransactionRepository.save(transaction);

        // 4. Create and persist the transaction line

        InventoryTransactionLine transactionLine =
                new InventoryTransactionLine(
                        organization,
                        transaction,
                        inventoryUnit,
                        location,
                        location,
                        newQuantity,
                        newNetWeight
                );

        inventoryTransactionLineRepository.save(transactionLine);

        // 5. Create the permanent adjustment audit record

        InventoryAdjustment adjustment = new InventoryAdjustment(
                organization,
                transactionLine,
                previousGrossWeight,
                newGrossWeight,
                previousTareWeight,
                newTareWeight,
                previousQuantity,
                newQuantity,
                previousPackageCount,
                newPackageCount,
                reason
        );

        inventoryAdjustmentRepository.save(adjustment);

        return inventoryUnit.getId();
    }

    private String normalizeOptionalText(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.strip();
    }
}