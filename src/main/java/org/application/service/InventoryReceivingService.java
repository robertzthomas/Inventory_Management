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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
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

    @Transactional(readOnly = true)
    public ReceiptDay receiptsToday(Long warehouseId) {
        permissionService.requirePermission(Permission.VIEW_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        ZoneId zone = warehouseId == null ? ZoneId.of("UTC")
                : ZoneId.of(warehouseRepository.findByOrganization_IdAndId(organizationId, warehouseId)
                        .orElseThrow(() -> new IllegalArgumentException("Warehouse not found")).getTimeZone());
        Instant now = Instant.now();
        LocalDate day = now.atZone(zone).toLocalDate();
        LocalDateTime startUtc = LocalDateTime.ofInstant(day.atStartOfDay(zone).toInstant(), ZoneOffset.UTC);
        LocalDateTime endUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

        var receipts = jdbc.query("""
                SELECT line.id, u.id AS unit_id, w.id AS warehouse_id, w.name AS warehouse,
                       w.time_zone, tx.transaction_utc, tx.transaction_date, u.pallet_number,
                       item.name AS product, loc.code AS location, u.net_weight, u.status
                FROM inventory_transactions tx
                JOIN inventory_transaction_lines line
                    ON line.organization_id = tx.organization_id AND line.transaction_id = tx.id
                JOIN inventory_units u ON u.organization_id = line.organization_id AND u.id = line.inventory_unit_id
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                JOIN items item ON item.organization_id = u.organization_id AND item.id = u.item_id
                LEFT JOIN locations loc ON loc.organization_id = u.organization_id AND loc.id = u.location_id
                WHERE tx.organization_id = ? AND tx.transaction_type = 'RECEIVE'
                    AND (? IS NULL OR tx.warehouse_id = ?) AND u.status <> 'VOIDED'
                    AND (tx.transaction_utc BETWEEN ? AND ?
                         OR (tx.transaction_utc IS NULL AND tx.transaction_date BETWEEN ? AND ?))
                """, (row, index) -> new ReceiptRow(row.getLong("id"), row.getLong("unit_id"),
                row.getLong("warehouse_id"), row.getString("warehouse"), receiptTime(row),
                row.getString("pallet_number"), row.getString("product"), row.getString("location"),
                row.getBigDecimal("net_weight"), row.getString("status")),
                organizationId, warehouseId, warehouseId, startUtc, endUtc, startUtc.minusDays(1), endUtc.plusDays(1));
        return new ReceiptDay(day, zone.getId(), receipts.stream()
                .filter(row -> !row.receivedAt().isAfter(now) && row.receivedAt().atZone(zone).toLocalDate().equals(day))
                .sorted(Comparator.comparing(ReceiptRow::receivedAt).thenComparingLong(ReceiptRow::id).reversed())
                .toList());
    }

    public void voidReceipt(long receiptLineId) {
        permissionService.requirePermission(Permission.ADJUST_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        var receipt = jdbc.query("""
                SELECT line.inventory_unit_id, w.id AS warehouse_id, w.time_zone,
                       tx.transaction_utc, tx.transaction_date
                FROM inventory_transaction_lines line
                JOIN inventory_transactions tx ON tx.organization_id = line.organization_id AND tx.id = line.transaction_id
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                WHERE line.organization_id = ? AND line.id = ? AND tx.transaction_type = 'RECEIVE'
                """, (row, index) -> new ReceiptTarget(row.getLong("inventory_unit_id"),
                row.getLong("warehouse_id"), receiptTime(row)), organizationId, receiptLineId)
                .stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Receipt not found"));

        permissionService.requireWarehouseWrite(receipt.warehouseId());
        var warehouse = warehouseRepository.findLockedByOrganization_IdAndIdAndActiveTrue(
                organizationId, receipt.warehouseId())
                .orElseThrow(() -> new IllegalArgumentException("Warehouse is unavailable"));
        var unit = inventoryUnitRepository.findLockedByOrganization_IdAndId(organizationId, receipt.unitId())
                .filter(found -> found.getWarehouse().getId().equals(warehouse.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Receipt unit not found"));
        if ("VOIDED".equals(unit.getStatus())) return;
        if (!"AVAILABLE".equals(unit.getStatus())) {
            throw new IllegalArgumentException("Only available units can be deleted from receiving");
        }
        ZoneId zone = ZoneId.of(warehouse.getTimeZone());
        Instant now = Instant.now();
        if (receipt.receivedAt().isAfter(now)
                || !receipt.receivedAt().atZone(zone).toLocalDate().equals(now.atZone(zone).toLocalDate())) {
            throw new IllegalArgumentException("Only today's receipts can be deleted from receiving");
        }

        Location source = unit.getLocation();
        BigDecimal weight = unit.getGrossWeight().subtract(unit.getTareWeight());
        if (inventoryBalanceRepository.decrementBalance(organizationId, warehouse.getId(),
                source == null ? null : source.getId(), unit.getItem().getId(), unit.getQuantity(), weight, 1) != 1) {
            throw new IllegalArgumentException("The inventory balance must be reconciled before deleting this receipt");
        }
        unit.setStatus("VOIDED");
        unit.setLocation(null);

        var transaction = new InventoryTransaction(unit.getOrganization(), warehouse,
                InventoryTransactionType.VOID_RECEIPT.name(),
                userRepository.getReferenceById(organizationContext.getCurrentUserId()));
        transaction.setNotes("Receipt deleted from Receiving");
        transaction.setReferenceNumber("RECEIPT-LINE-" + receiptLineId);
        inventoryTransactionRepository.save(transaction);
        inventoryTransactionLineRepository.save(new InventoryTransactionLine(
                unit.getOrganization(), transaction, unit, source, null, unit.getQuantity(), weight));
    }

    private Instant receiptTime(ResultSet row) throws SQLException {
        LocalDateTime utc = row.getObject("transaction_utc", LocalDateTime.class);
        return utc == null
                ? row.getObject("transaction_date", LocalDateTime.class)
                        .atZone(ZoneId.of(row.getString("time_zone"))).toInstant()
                : utc.toInstant(ZoneOffset.UTC);
    }

    public record ReceiptDay(LocalDate date, String timeZone, List<ReceiptRow> rows) {}

    public record ReceiptRow(long id, long unitId, long warehouseId, String warehouse, Instant receivedAt,
                             String palletNumber, String product, String location, BigDecimal weight, String status) {}

    private record ReceiptTarget(long unitId, long warehouseId, Instant receivedAt) {}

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