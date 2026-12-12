package org.application.web.controller;

import org.application.dto.DailyReceivingDto;
import org.application.dto.InventoryOverviewDto;
import org.application.dto.InventoryFilterOptions;
import org.application.dto.InventoryLocationStock;
import org.application.dto.InventoryPageDto;
import org.application.service.InventoryService;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class InventoryWorkspaceController {
    private final InventoryService inventory;

    public InventoryWorkspaceController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/api/inventory/units")
    public InventoryPageDto list(
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) Long itemId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(defaultValue = "received") String sortBy,
            @RequestParam(defaultValue = "DESC") Sort.Direction direction) {
        return inventory.listUnits(warehouseId, locationId, itemId, status, search, page, size, sortBy, direction);
    }

    @GetMapping("/api/inventory/locations/stock")
    public List<InventoryLocationStock> stockByLocation(@RequestParam(required = false) Long warehouseId) {
        return inventory.stockByLocation(warehouseId);
    }

    @GetMapping("/api/inventory/filters")
    public InventoryFilterOptions filters() {
        return inventory.filterOptions();
    }

    @GetMapping("/api/inventory/overview")
    public InventoryOverviewDto overview(@RequestParam(required = false) Long warehouseId,
            @RequestParam(defaultValue = "false") boolean availableOnly) {
        return inventory.overview(warehouseId, availableOnly);
    }

    @GetMapping("/api/inventory/receiving/today")
    public DailyReceivingDto receivingToday(@RequestParam(required = false) Long warehouseId) {
        return inventory.receivingToday(warehouseId);
    }
}
