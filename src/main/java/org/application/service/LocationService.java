package org.application.service;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.application.dto.CreateLocationRequest;
import org.application.dto.LocationDto;
import org.application.dto.UpdateLocationRequest;
import org.application.entity.Location;
import org.application.entity.Warehouse;
import org.application.repo.InventoryBalanceRepository;
import org.application.repo.InventoryUnitRepository;
import org.application.repo.LocationRepository;
import org.application.repo.WarehouseRepository;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.validation.annotation.Validated;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@Validated
@Transactional(readOnly = true)
public class LocationService {

    private final LocationRepository locationRepository;

    private final WarehouseRepository warehouseRepository;
    private final InventoryUnitRepository inventoryUnitRepository;
    private final InventoryBalanceRepository inventoryBalanceRepository;
    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;
    private final EntityManager entityManager;

    public LocationService(
            LocationRepository locationRepository,
            WarehouseRepository warehouseRepository,
            InventoryUnitRepository inventoryUnitRepository,
            InventoryBalanceRepository inventoryBalanceRepository,
            OrganizationContext organizationContext,
            PermissionService permissionService,
            EntityManager entityManager) {
        this.locationRepository = locationRepository;
        this.warehouseRepository = warehouseRepository;
        this.inventoryUnitRepository = inventoryUnitRepository;
        this.inventoryBalanceRepository = inventoryBalanceRepository;
        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
        this.entityManager = entityManager;
    }

    public List<Location> getActiveLocations(Long organizationId) {
        return locationRepository
                .findAllByOrganization_IdAndActiveTrueOrderByCodeAsc(
                        organizationId);
    }

    public List<Location> getActiveWarehouseLocations(
            Long organizationId,
            Long warehouseId) {
        return locationRepository
                .findAllByOrganization_IdAndWarehouse_IdAndActiveTrueOrderByCodeAsc(
                        organizationId, warehouseId);
    }

    public List<String> getActiveLocationNames(Long organizationId) {
        return getActiveLocations(organizationId)
                .stream()
                .map(Location::getName)
                .toList();
    }

    public List<LocationDto> getLocations(Long warehouseId) {
        Long organizationId = requireLocationManagement();
        var locations = warehouseId == null
                ? locationRepository.findAllByOrganization_IdOrderByWarehouse_IdAscCodeAsc(organizationId)
                : locationRepository.findAllByOrganization_IdAndWarehouse_IdOrderByCodeAsc(organizationId, warehouseId);
        return locations.stream()
                .map(this::toDto)
                .toList();
    }

    public LocationDto getLocation(Long locationId) {
        return toDto(findLocation(requireLocationManagement(), locationId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LocationDto createLocation(@NotNull @Valid CreateLocationRequest request) {
        Long organizationId = requireLocationManagement();
        Warehouse warehouse = lockWarehouse(organizationId, request.warehouseId());
        requireActiveWarehouse(warehouse);
        Location parent = validateParent(organizationId, warehouse.getId(),
                request.parentLocationId(), null, true);
        String code = normalizeCode(request.code());
        if (locationRepository.existsByOrganization_IdAndWarehouse_IdAndCodeIgnoreCase(
                organizationId, warehouse.getId(), code)) {
            throw new IllegalArgumentException("Location code already exists in this warehouse");
        }

        Location location = new Location(warehouse.getOrganization(), warehouse,
                request.name().strip(), code, normalizeType(request.locationType()));
        location.setParentLocation(parent);
        return saveLocation(location);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LocationDto updateLocation(Long locationId, @NotNull @Valid UpdateLocationRequest request) {
        Long organizationId = requireLocationManagement();
        Warehouse warehouse = lockLocationWarehouse(organizationId, locationId);
        Location location = findLocation(organizationId, locationId);
        if (location.isActive()) {
            requireActiveWarehouse(warehouse);
        }
        Location parent = validateParent(organizationId, warehouse.getId(),
                request.parentLocationId(), locationId, location.isActive());
        String code = normalizeCode(request.code());
        if (locationRepository.existsByOrganization_IdAndWarehouse_IdAndCodeIgnoreCaseAndIdNot(
                organizationId, warehouse.getId(), code, locationId)) {
            throw new IllegalArgumentException("Location code already exists in this warehouse");
        }

        String type = normalizeType(request.locationType());
        boolean outbound = "OUTBOUND_SCAN".equals(location.getLocationType());
        if (outbound && !"OUTBOUND_SCAN".equals(type)) {
            throw new IllegalArgumentException("The type of a scanner staging location cannot be changed");
        }
        if (!outbound && "OUTBOUND_SCAN".equals(type)
                && inventoryUnitRepository.existsByOrganization_IdAndWarehouse_IdAndLocation_IdAndStatusNotIn(
                        organizationId, warehouse.getId(), locationId, List.of("SHIPPED", "VOIDED"))) {
            throw new IllegalArgumentException("Empty the location before making it a scanner staging location");
        }
        location.setName(request.name().strip());
        location.setCode(code);
        location.setLocationType(type);
        location.setParentLocation(parent);
        return saveLocation(location);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LocationDto activateLocation(Long locationId) {
        Long organizationId = requireLocationManagement();
        Warehouse warehouse = lockLocationWarehouse(organizationId, locationId);
        Location location = findLocation(organizationId, locationId);
        requireActiveWarehouse(warehouse);
        validateParent(organizationId, warehouse.getId(),
                parentId(location), locationId, true);
        if (location.isActive()) {
            return toDto(location);
        }
        location.setActive(true);
        return saveLocation(location);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LocationDto deactivateLocation(Long locationId) {
        Long organizationId = requireLocationManagement();
        Warehouse warehouse = lockLocationWarehouse(organizationId, locationId);
        Location location = findLocation(organizationId, locationId);
        if (!location.isActive()) {
            return toDto(location);
        }
        if (hasActiveDescendants(organizationId, warehouse.getId(), locationId)) {
            throw new IllegalArgumentException("Deactivate all descendant locations first");
        }
        if (inventoryUnitRepository.existsByOrganization_IdAndWarehouse_IdAndLocation_IdAndStatusNotIn(
                organizationId, warehouse.getId(), locationId, List.of("SHIPPED", "VOIDED"))) {
            throw new IllegalArgumentException("Location still contains non-shipped inventory");
        }
        if (inventoryBalanceRepository.hasNonzeroLocationBalance(
                organizationId, warehouse.getId(), locationId) != 0) {
            throw new IllegalArgumentException("Location inventory balances must be reconciled");
        }

        location.setActive(false);
        return saveLocation(location);
    }

    private Long requireLocationManagement() {
        permissionService.requirePermission(Permission.MANAGE_LOCATIONS);
        return organizationContext.getCurrentOrganizationId();
    }

    private Location findLocation(Long organizationId, Long locationId) {
        return locationRepository.findByOrganization_IdAndId(organizationId, locationId)
                .orElseThrow(() -> new IllegalArgumentException("Location not found"));
    }

    private Warehouse lockLocationWarehouse(Long organizationId, Long locationId) {
        Long warehouseId = locationRepository.findWarehouseId(organizationId, locationId)
                .orElseThrow(() -> new IllegalArgumentException("Location not found"));
        return lockWarehouse(organizationId, warehouseId);
    }

    // Serialize hierarchy edits and exclude receiving and movement until commit.
    private Warehouse lockWarehouse(Long organizationId, Long warehouseId) {
        Warehouse warehouse = warehouseRepository.findLockedByOrganization_IdAndId(organizationId, warehouseId)
                .orElseThrow(() -> new IllegalArgumentException("Warehouse not found"));
        permissionService.requireWarehouseWrite(warehouse.getId());
        return warehouse;
    }

    private void requireActiveWarehouse(Warehouse warehouse) {
        if (!warehouse.isActive()) {
            throw new IllegalArgumentException("Warehouse must be active");
        }
    }

    private Location validateParent(
            Long organizationId, Long warehouseId, Long parentId, Long locationId,
            boolean requireActive) {
        if (parentId == null) {
            return null;
        }
        Location parent = findLocation(organizationId, parentId);
        Set<Long> visited = new HashSet<>();
        for (Location ancestor = parent; ancestor != null; ancestor = ancestor.getParentLocation()) {
            if (!ancestor.getWarehouse().getId().equals(warehouseId)
                    || !ancestor.getOrganization().getId().equals(organizationId)) {
                throw new IllegalArgumentException("Parent must belong to the same warehouse");
            }
            if (ancestor.getId().equals(locationId) || !visited.add(ancestor.getId())) {
                throw new IllegalArgumentException("Location hierarchy cannot contain a cycle");
            }
            if (requireActive && !ancestor.isActive()) {
                throw new IllegalArgumentException("All parent locations must be active");
            }
        }
        return parent;
    }

    private boolean hasActiveDescendants(Long organizationId, Long warehouseId, Long locationId) {
        Map<Long, List<Location>> children = new HashMap<>();
        for (Location location : locationRepository.findAllByOrganization_IdAndWarehouse_Id(
                organizationId, warehouseId)) {
            children.computeIfAbsent(parentId(location), id -> new ArrayList<>()).add(location);
        }

        var pending = new ArrayDeque<Long>();
        Set<Long> visited = new HashSet<>();
        pending.add(locationId);
        visited.add(locationId);
        while (!pending.isEmpty()) {
            for (Location child : children.getOrDefault(pending.removeFirst(), List.of())) {
                if (visited.add(child.getId())) {
                    if (child.isActive()) {
                        return true;
                    }
                    pending.addLast(child.getId());
                }
            }
        }
        return false;
    }

    private Long parentId(Location location) {
        Location parent = location.getParentLocation();
        return parent == null ? null : parent.getId();
    }

    private String normalizeCode(String code) {
        String normalized = code.strip().toUpperCase(Locale.ROOT);
        if (normalized.codePointCount(0, normalized.length()) > 50) {
            throw new IllegalArgumentException("Location code cannot exceed 50 characters");
        }
        return normalized;
    }

    private String normalizeType(String type) {
        if (type == null || type.isBlank()) return "STORAGE";
        return "OUTBOUND_SCAN".equalsIgnoreCase(type.strip()) ? "OUTBOUND_SCAN" : type.strip();
    }

    private LocationDto saveLocation(Location location) {
        locationRepository.saveAndFlush(location);
        entityManager.refresh(location);
        return toDto(location);
    }

    private LocationDto toDto(Location location) {
        return new LocationDto(location.getId(), location.getWarehouse().getId(),
                location.getWarehouse().getName(), parentId(location),
                location.getName(), location.getCode(),
                location.getLocationType(), location.isActive(),
                location.getCreatedAt(), location.getUpdatedAt());
    }
}
