package org.application.web.controller;

import org.application.dto.OnHandReport;
import org.application.dto.WarehouseActivityReport;
import org.application.service.InventoryAnalyticsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
public class InventoryAnalyticsController {

    private final InventoryAnalyticsService analytics;

    public InventoryAnalyticsController(InventoryAnalyticsService analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/api/inventory/analytics/on-hand")
    public OnHandReport onHand(
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long locationId,
            @RequestParam(required = false) String product,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return analytics.onHand(warehouseId, locationId, product, page, size);
    }

    @GetMapping("/api/inventory/analytics/activity")
    public WarehouseActivityReport activity(@RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekOf) {
        return analytics.activity(warehouseId, weekOf);
    }
}
