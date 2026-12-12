package org.application.service;

import org.application.dto.InventoryCatalogDto;
import org.application.security.OrganizationContext;
import org.application.security.Permission;
import org.application.security.PermissionService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class InventoryCatalogService {

    private final WarehouseService warehouseService;
    private final LocationService locationService;
    private final ItemService itemService;
    private final PackagingTypeService packagingTypeService;

    private final OrganizationContext organizationContext;
    private final PermissionService permissionService;

    public InventoryCatalogService(
            WarehouseService warehouseService,
            LocationService locationService,
            ItemService itemService,
            PackagingTypeService packagingTypeService,
            OrganizationContext organizationContext,
            PermissionService permissionService) {

        this.warehouseService = warehouseService;
        this.locationService = locationService;
        this.itemService = itemService;
        this.packagingTypeService = packagingTypeService;

        this.organizationContext = organizationContext;
        this.permissionService = permissionService;
    }

    public InventoryCatalogDto getInventoryCatalog() {

        permissionService.requirePermission(
                Permission.VIEW_INVENTORY
        );

        Long organizationId =
                organizationContext.getCurrentOrganizationId();

        List<InventoryCatalogDto.WarehouseOption> warehouses =
                warehouseService.getActiveWarehouses(organizationId)
                        .stream()
                        .map(warehouse ->
                                new InventoryCatalogDto.WarehouseOption(
                                        warehouse.getId(),
                                        warehouse.getName(),
                                        warehouse.getCode(),
                                        warehouse.usesSupersackReceiving()
                                )
                        )
                        .toList();

        List<Long> activeWarehouseIds = warehouses.stream()
                .map(InventoryCatalogDto.WarehouseOption::id)
                .toList();

        List<InventoryCatalogDto.LocationOption> locations =
                locationService.getActiveLocations(organizationId)
                        .stream()
                        .filter(location ->
                                activeWarehouseIds.contains(
                                        location.getWarehouse().getId()
                                )
                        )
                        .map(location ->
                                new InventoryCatalogDto.LocationOption(
                                        location.getId(),
                                        location.getWarehouse().getId(),
                                        location.getName(),
                                        location.getCode(),
                                        location.getLocationType()
                                )
                        )
                        .toList();

        List<InventoryCatalogDto.ItemOption> items =
                itemService.getActiveItems(organizationId)
                        .stream()
                        .map(item ->
                                new InventoryCatalogDto.ItemOption(
                                        item.getId(),
                                        item.getName(),
                                        item.getSku(),
                                        item.getUnitOfMeasure()
                                )
                        )
                        .toList();

        List<InventoryCatalogDto.PackagingTypeOption> packagingTypes =
                packagingTypeService.getActivePackagingTypes(organizationId)
                        .stream()
                        .map(packagingType ->
                                new InventoryCatalogDto.PackagingTypeOption(
                                        packagingType.getId(),
                                        packagingType.getName()
                                )
                        )
                        .toList();

        var home = permissionService.getHomeWarehouse().orElse(null);
        return new InventoryCatalogDto(
                warehouses,
                locations,
                items,
                packagingTypes,
                home == null ? null : home.getId(),
                home == null ? null : home.getName()
        );
    }
}