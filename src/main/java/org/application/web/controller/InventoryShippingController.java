package org.application.web.controller;

import jakarta.validation.Valid;

import org.application.dto.ShipInventoryRequest;
import org.application.service.InventoryShippingService;
import org.application.service.ShipmentHistoryService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryShippingController {

    private final InventoryShippingService inventoryShippingService;
    private final ShipmentHistoryService history;

    public InventoryShippingController(
            InventoryShippingService inventoryShippingService, ShipmentHistoryService history) {

        this.inventoryShippingService = inventoryShippingService;
        this.history = history;
    }

    @GetMapping("/stages")
    public List<ShipmentHistoryService.Stage> stages(@RequestParam(required = false) Long warehouseId) {
        return history.stages(warehouseId);
    }

    @GetMapping("/shipments")
    public List<ShipmentHistoryService.Shipment> recent(@RequestParam(required = false) Long warehouseId) {
        return history.recent(warehouseId);
    }

    @GetMapping("/shipments/{warehouseId}/{shipmentId}/pallets")
    public List<ShipmentHistoryService.Pallet> pallets(@PathVariable long warehouseId, @PathVariable String shipmentId) {
        return history.pallets(warehouseId, shipmentId);
    }

    @PostMapping("/ship")
    public ResponseEntity<Map<String, Object>> shipInventory(
            @Valid @RequestBody ShipInventoryRequest request) {

        Long inventoryUnitId =
                inventoryShippingService.shipInventory(request);

        return ResponseEntity.ok(
                Map.of(
                        "success", true,
                        "message", "Inventory shipped successfully",
                        "inventoryUnitId", inventoryUnitId
                )
        );
    }
}