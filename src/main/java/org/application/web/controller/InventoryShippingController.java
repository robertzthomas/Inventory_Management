package org.application.web.controller;

import jakarta.validation.Valid;

import org.application.dto.ShipInventoryRequest;
import org.application.service.InventoryShippingService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryShippingController {

    private final InventoryShippingService inventoryShippingService;

    public InventoryShippingController(
            InventoryShippingService inventoryShippingService) {

        this.inventoryShippingService = inventoryShippingService;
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