package org.application.dto;

import java.util.List;

public record InventoryFilterOptions(
        List<InventoryCatalogDto.WarehouseOption> warehouses,
        List<InventoryCatalogDto.LocationOption> locations,
        List<InventoryCatalogDto.ItemOption> items) {
}
