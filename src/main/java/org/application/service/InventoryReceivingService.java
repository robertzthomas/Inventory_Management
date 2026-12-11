package org.application.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.application.dto.ReceiveInventoryRequest;
import org.application.dto.SupersackReceipt;
import org.springframework.jdbc.core.JdbcTemplate;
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
import java.util.Locale;

@Service
@Validated
@Transactional(isolation = Isolation.READ_COMMITTED)
public class InventoryReceivingService {

    private final InventoryUnitRepository inventoryUnitRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final InventoryTransactionLineRepository inventoryTransactionLineRepository;

    private final WarehouseRepository warehouseRepository;
    private final LocationRepository locationRepository;
    private final ItemRepository itemRepository;
    private final PackagingTypeRepository packagingTypeRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public InventoryReceivingService(
            InventoryUnitRepository inventoryUnitRepository,
            InventoryBalanceRepository inventoryBalanceRepository,
            InventoryTransactionRepository inventoryTransactionRepository,
            InventoryTransactionLineRepository inventoryTransactionLineRepository,
            WarehouseRepository warehouseRepository,
            LocationRepository locationRepository,
            ItemRepository itemRepository,
            PackagingTypeRepository packagingTypeRepository,
            UserRepository userRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService, JdbcTemplate jdbc) {

        this.inventoryUnitRepository = inventoryUnitRepository;
        this.inventoryBalanceRepository = inventoryBalanceRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.inventoryTransactionLineRepository = inventoryTransactionLineRepository;

        this.warehouseRepository = warehouseRepository;
        this.locationRepository = locationRepository;
        this.itemRepository = itemRepository;
        this.packagingTypeRepository = packagingTypeRepository;
        this.userRepository = userRepository;

        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
        this.jdbc = jdbc;
    }

    public Long receiveSupersacks(@NotNull @Valid SupersackReceipt request) {
        permissionService.requirePermission(Permission.RECEIVE_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        long warehouseId = request.warehouseId();
        warehouseRepository.findLockedByOrganization_IdAndIdAndActiveTrue(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Invalid warehouse"));
        permissionService.requireWarehouseWrite(warehouseId);

        Integer serial = jdbc.queryForObject("""
                SELECT next_supersack_label FROM warehouses WHERE organization_id = ? AND id = ?
                """, Integer.class, organizationId, warehouseId);
        if (serial == null || serial < 1_000_000 || serial > 9_999_999) {
            throw new IllegalArgumentException("This warehouse has no available supersack label sequence");
        }
        var stages = jdbc.queryForList("""
                SELECT id FROM locations WHERE organization_id = ? AND warehouse_id = ?
                AND active AND location_type = 'STAGING'
                """, Long.class, organizationId, warehouseId);
        if (stages.size() != 1) {
            throw new IllegalArgumentException("Configure exactly one active inbound staging location");
        }
        var packaging = jdbc.queryForList("""
                SELECT id FROM packaging_types WHERE organization_id = ? AND active AND name = 'Supersack'
                """, Long.class, organizationId);
        if (packaging.size() != 1) throw new IllegalArgumentException("Configure an active Supersack packaging type");

        BigDecimal tare = BigDecimal.valueOf(65 + 6L * (request.packageCount() - 1));
        BigDecimal net = request.grossWeight().subtract(tare);
        if (net.signum() <= 0) throw new IllegalArgumentException("Total weight must be greater than the calculated tare");

        String label = String.format(Locale.ROOT, "%s-BIN-%07d", request.prefix(), serial);
        long unitId = receiveInventory(new ReceiveInventoryRequest(warehouseId, stages.getFirst(), request.itemId(),
                packaging.getFirst(), serial + "-001", label, request.grossWeight(), tare,
                request.packageCount(), net, label, null));
        jdbc.update("UPDATE warehouses SET next_supersack_label = ? WHERE organization_id = ? AND id = ?",
                serial + 1, organizationId, warehouseId);
        return unitId;
    }

    public Long receiveInventory(
            @NotNull @Valid ReceiveInventoryRequest request) {

        // Authorization and authenticated organization context

        permissionService.requirePermission(
                Permission.RECEIVE_INVENTORY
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

        // Organization-scoped catalog validation

        Warehouse warehouse = warehouseRepository
                .findLockedByOrganization_IdAndIdAndActiveTrue(
                        organizationId,
                        request.warehouseId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException("Invalid warehouse")
                );

        permissionService.requireWarehouseWrite(warehouse.getId());
        Organization organization = warehouse.getOrganization();

        Location location = locationRepository
                .findByOrganization_IdAndWarehouse_IdAndIdAndActiveTrue(
                        organizationId,
                        warehouse.getId(),
                        request.locationId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException("Invalid warehouse location")
                );

        if ("OUTBOUND_SCAN".equals(location.getLocationType())) {
            throw new IllegalArgumentException("Receive inventory into a storage or receiving location");
        }

        Item item = itemRepository
                .findLockedByOrganization_IdAndIdAndActiveTrue(
                        organizationId,
                        request.itemId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException("Invalid product")
                );

        PackagingType packagingType = packagingTypeRepository
                .findLockedByOrganization_IdAndIdAndActiveTrue(
                        organizationId,
                        request.packagingTypeId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException("Invalid packaging type")
                );

        // Normalize request values

        String palletNumber = request.palletNumber().strip();
        String labelCode = request.labelCode().strip();

        String referenceNumber =
                normalizeOptionalText(request.referenceNumber());

        String notes =
                normalizeOptionalText(request.notes());

        // Duplicate identifier validation

        if (inventoryUnitRepository
                .existsByOrganization_IdAndPalletNumberIgnoreCase(
                        organizationId,
                        palletNumber
                )) {

            throw new IllegalArgumentException(
                    "Unit ID already exists"
            );
        }

        if (inventoryUnitRepository
                .existsByOrganization_IdAndLabelCodeIgnoreCase(
                        organizationId,
                        labelCode
                )) {

            throw new IllegalArgumentException(
                    "Label code already exists"
            );
        }

        // Calculate net weight for balance and transaction records

        BigDecimal netWeight = request.grossWeight()
                .subtract(request.tareWeight());

        // 1. Create and persist the inventory unit

        InventoryUnit inventoryUnit = new InventoryUnit(
                organization,
                warehouse,
                item,
                palletNumber
        );

        inventoryUnit.setLocation(location);
        inventoryUnit.setPackagingType(packagingType);
        inventoryUnit.setLabelCode(labelCode);
        inventoryUnit.setGrossWeight(request.grossWeight());
        inventoryUnit.setTareWeight(request.tareWeight());
        inventoryUnit.setPackageCount(request.packageCount());
        inventoryUnit.setQuantity(request.quantity());
        inventoryUnit.setStatus("AVAILABLE");

        inventoryUnitRepository.saveAndFlush(inventoryUnit);

        // 2. Atomically increment the inventory balance

        inventoryBalanceRepository.incrementBalance(
                organizationId,
                warehouse.getId(),
                location.getId(),
                item.getId(),
                request.quantity(),
                netWeight,
                1
        );

        // 3. Create and persist the transaction header

        InventoryTransaction transaction = new InventoryTransaction(
                organization,
                warehouse,
                InventoryTransactionType.RECEIVE.name(),
                performedBy
        );

        transaction.setReferenceNumber(referenceNumber);
        transaction.setNotes(notes);

        inventoryTransactionRepository.save(transaction);

        // 4. Create and persist the transaction line

        InventoryTransactionLine transactionLine =
                new InventoryTransactionLine(
                        organization,
                        transaction,
                        inventoryUnit,
                        null,
                        location,
                        request.quantity(),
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