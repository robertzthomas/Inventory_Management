package org.application.service;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.application.dto.CreateWarehouseRequest;
import org.application.dto.UpdateWarehouseRequest;
import org.application.dto.WarehouseDto;
import org.application.entity.Warehouse;
import org.application.repo.InventoryBalanceRepository;
import org.application.repo.InventoryUnitRepository;
import org.application.repo.LocationRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.application.repo.WarehouseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@Validated
@Transactional(readOnly = true)
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;

    private final LocationRepository locationRepository;
    private final InventoryUnitRepository inventoryUnitRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;
    private final EntityManager entityManager;

    public WarehouseService(
            WarehouseRepository warehouseRepository,
            LocationRepository locationRepository,
            InventoryUnitRepository inventoryUnitRepository,
            InventoryBalanceRepository inventoryBalanceRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService,
            EntityManager entityManager) {
        this.warehouseRepository = warehouseRepository;
        this.locationRepository = locationRepository;
        this.inventoryUnitRepository = inventoryUnitRepository;
        this.inventoryBalanceRepository = inventoryBalanceRepository;
        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
        this.entityManager = entityManager;
    }

    public List<Warehouse> getActiveWarehouses(Long organizationId) {
        return warehouseRepository
                .findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
                        organizationId);
    }

    public Optional<Warehouse> getActiveWarehouse(
            Long organizationId,
            Long warehouseId) {
        return warehouseRepository
                .findByOrganization_IdAndIdAndActiveTrue(
                        organizationId, warehouseId);
    }

    public List<WarehouseDto> getWarehouses(Long warehouseId) {
        Long organizationId = requireWarehouseManagement();
        var warehouses = warehouseId == null
                ? warehouseRepository.findAllByOrganization_IdOrderByNameAscIdAsc(organizationId)
                : warehouseRepository.findByOrganization_IdAndId(organizationId, warehouseId).stream().toList();
        return warehouses.stream()
                .map(this::toDto)
                .toList();
    }

    public WarehouseDto getWarehouse(Long warehouseId) {
        Long organizationId = requireWarehouseManagement();
        return warehouseRepository.findByOrganization_IdAndId(organizationId, warehouseId)
                .map(this::toDto)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse not found"));
    }

    @Transactional
    public WarehouseDto createWarehouse(@Valid @NotNull CreateWarehouseRequest request) {
        permissionService.requirePermission(Permission.MANAGE_WAREHOUSES);
        var organization = organizationContext.getCurrentMembership().getOrganization();
        String code = normalizeCode(request.code());
        if (warehouseRepository.existsByOrganization_IdAndCodeIgnoreCase(
                organization.getId(), code)) {
            throw new IllegalArgumentException("Warehouse code already exists");
        }

        Warehouse warehouse = new Warehouse(organization, request.name().strip(), code);
        setAddress(warehouse, request.addressLine1(), request.addressLine2(), request.city(),
                request.state(), request.postalCode(), request.country());
        applyTimeZone(warehouse, request.timeZone());
        return saveWarehouse(warehouse);
    }

    @Transactional
    public WarehouseDto updateWarehouse(
            Long warehouseId, @Valid @NotNull UpdateWarehouseRequest request) {
        Long organizationId = requireWarehouseManagement();
        Warehouse warehouse = findLockedWarehouse(organizationId, warehouseId);
        String code = normalizeCode(request.code());
        if (warehouseRepository.existsByOrganization_IdAndCodeIgnoreCaseAndIdNot(
                organizationId, code, warehouseId)) {
            throw new IllegalArgumentException("Warehouse code already exists");
        }

        warehouse.setName(request.name().strip());
        warehouse.setCode(code);
        setAddress(warehouse, request.addressLine1(), request.addressLine2(), request.city(),
                request.state(), request.postalCode(), request.country());
        applyTimeZone(warehouse, request.timeZone());
        return saveWarehouse(warehouse);
    }

    @Transactional
    public WarehouseDto activateWarehouse(Long warehouseId) {
        Long organizationId = requireWarehouseManagement();
        Warehouse warehouse = findLockedWarehouse(organizationId, warehouseId);
        if (warehouse.isActive()) {
            return toDto(warehouse);
        }
        warehouse.setActive(true);
        return saveWarehouse(warehouse);
    }

    // Read the current inventory after acquiring the warehouse lock, even if
    // authorization queries ran before a concurrent receipt committed.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WarehouseDto deactivateWarehouse(Long warehouseId) {
        Long organizationId = requireWarehouseManagement();
        Warehouse warehouse = findLockedWarehouse(organizationId, warehouseId);
        if (!warehouse.isActive()) {
            return toDto(warehouse);
        }

        if (locationRepository.existsByOrganization_IdAndWarehouse_IdAndActiveTrue(
                organizationId, warehouseId)) {
            throw new IllegalArgumentException("Deactivate all warehouse locations first");
        }
        if (inventoryUnitRepository.existsByOrganization_IdAndWarehouse_IdAndStatusNotIn(
                organizationId, warehouseId, List.of("SHIPPED", "VOIDED"))) {
            throw new IllegalArgumentException("Warehouse still contains non-shipped inventory");
        }
        if (inventoryBalanceRepository.hasNonzeroBalance(organizationId, warehouseId) != 0) {
            throw new IllegalArgumentException("Warehouse inventory balances must be reconciled");
        }

        warehouse.setActive(false);
        return saveWarehouse(warehouse);
    }

    private Long requireWarehouseManagement() {
        permissionService.requirePermission(Permission.MANAGE_WAREHOUSES);
        return organizationContext.getCurrentOrganizationId();
    }

    private Warehouse findLockedWarehouse(Long organizationId, Long warehouseId) {
        Warehouse warehouse = warehouseRepository.findLockedByOrganization_IdAndId(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse not found"));
        permissionService.requireWarehouseWrite(warehouse.getId());
        return warehouse;
    }

    private void applyTimeZone(Warehouse warehouse, String rawZone) {
        if (rawZone == null || rawZone.isBlank()) {
            return;
        }
        String zone = rawZone.strip();
        if (!ZoneId.getAvailableZoneIds().contains(zone)) {
            throw new IllegalArgumentException("Enter an IANA timezone such as America/Chicago or UTC");
        }
        warehouse.setTimeZone(zone);
    }

    private String normalizeCode(String code) {
        String normalized = code.strip().toUpperCase(Locale.ROOT);
        if (normalized.codePointCount(0, normalized.length()) > 50) {
            throw new IllegalArgumentException("Warehouse code cannot exceed 50 characters");
        }
        return normalized;
    }

    private void setAddress(
            Warehouse warehouse, String addressLine1, String addressLine2,
            String city, String state, String postalCode, String country) {
        warehouse.setAddressLine1(normalizeOptionalText(addressLine1));
        warehouse.setAddressLine2(normalizeOptionalText(addressLine2));
        warehouse.setCity(normalizeOptionalText(city));
        warehouse.setState(normalizeOptionalText(state));
        warehouse.setPostalCode(normalizeOptionalText(postalCode));
        String normalizedCountry = normalizeOptionalText(country);
        warehouse.setCountry(normalizedCountry == null ? "USA" : normalizedCountry);
    }

    private String normalizeOptionalText(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private WarehouseDto saveWarehouse(Warehouse warehouse) {
        warehouseRepository.saveAndFlush(warehouse);
        entityManager.refresh(warehouse);
        return toDto(warehouse);
    }

    private WarehouseDto toDto(Warehouse warehouse) {
        return new WarehouseDto(
                warehouse.getId(), warehouse.getName(), warehouse.getCode(),
                warehouse.getAddressLine1(), warehouse.getAddressLine2(), warehouse.getCity(),
                warehouse.getState(), warehouse.getPostalCode(), warehouse.getCountry(), warehouse.getTimeZone(),
                warehouse.isActive(), warehouse.getCreatedAt(), warehouse.getUpdatedAt()
        );
    }
}
