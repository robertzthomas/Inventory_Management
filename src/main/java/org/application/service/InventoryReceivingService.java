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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@Validated
@Transactional(isolation = Isolation.READ_COMMITTED)
public class InventoryReceivingService {

    // New receipts store the load as their reference. Migrated pallets retain
    // their original transaction references and carry the load in the pallet ID.
    private static final String RECEIPT_LOAD = """
            CASE WHEN tx.reference_number REGEXP '^(CLO|MLO)-BIN[1-9][0-9]{6}$'
                THEN tx.reference_number
                WHEN u.pallet_number REGEXP '^(CLO|MLO)-BIN[1-9][0-9]{6}-[1-9][0-9]*$'
                THEN LEFT(u.pallet_number, 14)
            END
            """;

    private final InventoryUnitRepository inventoryUnitRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final InventoryTransactionLineRepository inventoryTransactionLineRepository;

    private final OrganizationRepository organizationRepository;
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
            OrganizationRepository organizationRepository,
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

        this.organizationRepository = organizationRepository;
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
    public ReceiptDay receipts(Long warehouseId, String loadCode) {
        permissionService.requirePermission(Permission.VIEW_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        ZoneId zone = warehouseId == null ? ZoneId.of("UTC")
                : ZoneId.of(warehouseRepository.findByOrganization_IdAndId(organizationId, warehouseId)
                        .orElseThrow(() -> new IllegalArgumentException("Warehouse not found")).getTimeZone());
        Instant now = Instant.now();
        LocalDate day = now.atZone(zone).toLocalDate();
        LocalDateTime startUtc = LocalDateTime.ofInstant(day.atStartOfDay(zone).toInstant(), ZoneOffset.UTC);
        LocalDateTime endUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

        List<Object> parameters = new ArrayList<>(Arrays.asList(organizationId, warehouseId, warehouseId));
        String filter;
        if (loadCode == null) {
            filter = """
                    AND (tx.transaction_utc BETWEEN ? AND ?
                         OR (tx.transaction_utc IS NULL AND tx.transaction_date BETWEEN ? AND ?))
                    """;
            parameters.addAll(List.of(startUtc, endUtc, startUtc.minusDays(1), endUtc.plusDays(1)));
        } else {
            filter = " AND (" + RECEIPT_LOAD + ") = ?";
            parameters.add(loadCode);
        }

        var receipts = jdbc.query("""
                SELECT line.id, u.id AS unit_id, w.id AS warehouse_id, w.name AS warehouse,
                       w.time_zone, tx.transaction_utc, tx.transaction_date, u.pallet_number, u.label_code,
                       item.name AS product, item.sku, loc.code AS location, u.net_weight, u.status, u.package_count
                FROM inventory_transactions tx
                JOIN inventory_transaction_lines line
                    ON line.organization_id = tx.organization_id AND line.transaction_id = tx.id
                JOIN inventory_units u ON u.organization_id = line.organization_id AND u.id = line.inventory_unit_id
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                JOIN items item ON item.organization_id = u.organization_id AND item.id = u.item_id
                LEFT JOIN locations loc ON loc.organization_id = u.organization_id AND loc.id = u.location_id
                WHERE tx.organization_id = ? AND tx.transaction_type = 'RECEIVE'
                    AND (? IS NULL OR tx.warehouse_id = ?) AND u.status <> 'VOIDED'
                """ + filter, (row, index) -> new ReceiptRow(row.getLong("id"), row.getLong("unit_id"),
                row.getLong("warehouse_id"), row.getString("warehouse"), receiptTime(row),
                row.getString("pallet_number"), row.getString("label_code"), row.getString("product"), row.getString("location"),
                row.getBigDecimal("net_weight"), row.getString("status"), row.getString("sku"), row.getString("time_zone"),
                row.getInt("package_count")),
                parameters.toArray());
        return new ReceiptDay(day, zone.getId(), receipts.stream()
                .filter(row -> !row.receivedAt().isAfter(now)
                        && (loadCode != null || row.receivedAt().atZone(zone).toLocalDate().equals(day)))
                .sorted(Comparator.comparing(ReceiptRow::receivedAt).thenComparingLong(ReceiptRow::id).reversed())
                .toList());
    }

    public void voidReceipt(long receiptLineId, String loadCode) {
        permissionService.requirePermission(Permission.ADJUST_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        var receipt = jdbc.query("""
                SELECT line.inventory_unit_id, w.id AS warehouse_id, w.time_zone,
                       tx.transaction_utc, tx.transaction_date,
                """ + RECEIPT_LOAD + """
                       AS load_code
                FROM inventory_transaction_lines line
                JOIN inventory_transactions tx ON tx.organization_id = line.organization_id AND tx.id = line.transaction_id
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                JOIN inventory_units u ON u.organization_id = line.organization_id AND u.id = line.inventory_unit_id
                WHERE line.organization_id = ? AND line.id = ? AND tx.transaction_type = 'RECEIVE'
                """, (row, index) -> new ReceiptTarget(row.getLong("inventory_unit_id"),
                row.getLong("warehouse_id"), receiptTime(row), row.getString("load_code")), organizationId, receiptLineId)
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
        if (loadCode != null && !loadCode.equalsIgnoreCase(receipt.loadCode())) {
            throw new IllegalArgumentException("The receipt does not belong to the selected load");
        }
        if (receipt.receivedAt().isAfter(now) || (loadCode == null
                && !receipt.receivedAt().atZone(zone).toLocalDate().equals(now.atZone(zone).toLocalDate()))) {
            throw new IllegalArgumentException("Select the receipt's load to delete an older receipt");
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

    Optional<LocalDate> receiptDate(long organizationId, long unitId) {
        return jdbc.query("""
                SELECT tx.transaction_utc, tx.transaction_date, w.time_zone
                FROM inventory_transaction_lines line
                JOIN inventory_transactions tx
                    ON tx.organization_id = line.organization_id AND tx.id = line.transaction_id
                JOIN warehouses w ON w.organization_id = tx.organization_id AND w.id = tx.warehouse_id
                WHERE line.organization_id = ? AND line.inventory_unit_id = ? AND tx.transaction_type = 'RECEIVE'
                ORDER BY line.id LIMIT 1
                """, (row, index) -> receiptTime(row).atZone(ZoneId.of(row.getString("time_zone"))).toLocalDate(),
                organizationId, unitId).stream().findFirst();
    }

    public record ReceiptDay(LocalDate date, String timeZone, List<ReceiptRow> rows) {}

    public record ReceiptRow(long id, long unitId, long warehouseId, String warehouse, Instant receivedAt,
                             String palletNumber, String labelCode, String product, String location, BigDecimal weight,
                             String status, String sku, String warehouseTimeZone, int packageCount) {}

    private record ReceiptTarget(long unitId, long warehouseId, Instant receivedAt, String loadCode) {}

    @Transactional(readOnly = true)
    public List<SupersackLoad> supersackLoads(Long warehouseId, String selected) {
        permissionService.requirePermission(Permission.VIEW_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        // Legacy loads have no creation time. Alternate the descending MLO and CLO lists.
        // Pallet IDs and QR codes are unique across the organization, even when receipts are scoped.
        return jdbc.query("""
                WITH ranked AS (
                    SELECT loads.load_code, COALESCE(pallets.last_position, 0) + 1 AS next_position,
                        COALESCE(pallets.other_warehouse_pallets, 0) AS other_warehouse_pallets,
                        ROW_NUMBER() OVER (ORDER BY loads.added_at DESC, loads.prefix_position, loads.load_code DESC)
                            AS recent_position
                    FROM (
                        SELECT load_code, MAX(added_at) AS added_at,
                            ROW_NUMBER() OVER (
                                PARTITION BY LEFT(load_code, 3), MAX(added_at) IS NULL
                                ORDER BY load_code DESC
                            ) AS prefix_position
                        FROM supersack_receiving_loads
                        WHERE organization_id = ? AND (? IS NULL OR warehouse_id = ?)
                        GROUP BY load_code
                    ) loads
                    LEFT JOIN (
                        SELECT LEFT(identifier, 14) AS load_code,
                            MAX(CAST(SUBSTRING(identifier, 16) AS UNSIGNED)) AS last_position,
                            SUM(CASE WHEN warehouse_id <> ? AND is_pallet AND status <> 'VOIDED'
                                THEN 1 ELSE 0 END) AS other_warehouse_pallets
                        FROM (
                            SELECT pallet_number AS identifier, warehouse_id, status, TRUE AS is_pallet
                            FROM inventory_units WHERE organization_id = ?
                            UNION ALL
                            SELECT label_code, warehouse_id, status, FALSE FROM inventory_units
                            WHERE organization_id = ? AND label_code <> pallet_number
                        ) identifiers
                        WHERE identifier REGEXP '^(CLO|MLO)-BIN[1-9][0-9]{6}-[1-9][0-9]{0,9}$'
                        GROUP BY LEFT(identifier, 14)
                    ) pallets ON pallets.load_code = loads.load_code
                )
                SELECT load_code, next_position, other_warehouse_pallets FROM (
                    SELECT load_code, next_position, other_warehouse_pallets, recent_position
                    FROM ranked
                    ORDER BY (load_code = ?) DESC, recent_position
                    LIMIT ?
                ) selected_loads ORDER BY recent_position
                """, (row, index) -> new SupersackLoad(row.getString("load_code"), row.getLong("next_position"),
                        row.getLong("other_warehouse_pallets")),
                organizationId, warehouseId, warehouseId, warehouseId, organizationId, organizationId, selected,
                warehouseId == null ? Long.MAX_VALUE : 10L);
    }

    public void addSupersackLoad(long warehouseId, String loadCode) {
        permissionService.requirePermission(Permission.RECEIVE_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        requireSupersackWarehouse(organizationId, warehouseId);
        saveSupersackLoad(organizationId, warehouseId, loadCode);
    }

    private void saveSupersackLoad(long organizationId, long warehouseId, String loadCode) {
        if (hasSupersackLoadRegistration(organizationId, warehouseId, loadCode)) return;

        // Serialize new registrations across warehouses, then recheck under the lock.
        organizationRepository.findLockedByIdAndActiveTrue(organizationId)
                .orElseThrow(() -> new AccessDeniedException("Organization is unavailable"));
        if (hasSupersackLoadRegistration(organizationId, warehouseId, loadCode)) return;

        jdbc.update("""
                INSERT INTO supersack_receiving_loads (organization_id, warehouse_id, load_code, added_at)
                VALUES (?, ?, ?, UTC_TIMESTAMP(6))
                """, organizationId, warehouseId, loadCode);
    }

    private boolean hasSupersackLoadRegistration(long organizationId, long warehouseId, String loadCode) {
        var registeredWarehouses = jdbc.queryForList("""
                SELECT warehouse_id FROM supersack_receiving_loads WHERE organization_id = ? AND load_code = ?
                """, Long.class, organizationId, loadCode);
        if (registeredWarehouses.contains(warehouseId)) return true;
        if (!registeredWarehouses.isEmpty()) {
            throw new IllegalArgumentException("This load is already registered to another warehouse");
        }
        return false;
    }

    private void requireSupersackWarehouse(long organizationId, long warehouseId) {
        permissionService.requireWarehouseWrite(warehouseId);
        var warehouse = warehouseRepository.findLockedByOrganization_IdAndIdAndActiveTrue(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Invalid warehouse"));
        if (!warehouse.usesSupersackReceiving()) {
            throw new IllegalArgumentException("Supersack receiving is unavailable for this warehouse");
        }
    }

    public record SupersackLoad(String loadCode, long nextPosition, long otherWarehousePallets) {}

    public Long receiveSupersacks(@NotNull @Valid SupersackReceipt request) {
        permissionService.requirePermission(Permission.RECEIVE_INVENTORY);
        long organizationId = organizationContext.getCurrentOrganizationId();
        long warehouseId = request.warehouseId();
        requireSupersackWarehouse(organizationId, warehouseId);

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

        String load = request.loadCode();
        saveSupersackLoad(organizationId, warehouseId, load);
        String palletId = load + "-" + request.palletSequence();
        return receiveInventory(new ReceiveInventoryRequest(warehouseId, stages.getFirst(), request.itemId(),
                packaging.getFirst(), palletId, palletId, request.grossWeight(), tare,
                request.packageCount(), net, load, null));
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
                .labelCodeExists(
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
