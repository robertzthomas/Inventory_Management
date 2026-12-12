package org.application.dto;

import java.util.List;

public record InventoryCatalogDto(

        List<WarehouseOption> warehouses,
        List<LocationOption> locations,
        List<ItemOption> items,
        List<PackagingTypeOption> packagingTypes,
        Long homeWarehouseId,
        String homeWarehouseName

) {

    public record WarehouseOption(
            Long id,
            String name,
            String code,
            boolean supersackReceiving
    ) {
    }

    public record LocationOption(
            Long id,
            Long warehouseId,
            String name,
            String code,
            String locationType
    ) {
    }

    public record ItemOption(
            Long id,
            String name,
            String sku,
            String unitOfMeasure
    ) {
    }

    public record PackagingTypeOption(
            Long id,
            String name
    ) {
    }
}