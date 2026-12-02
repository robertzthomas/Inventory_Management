package org.application.web.controller;

import jakarta.validation.Valid;

import org.application.dto.AdjustInventoryRequest;
import org.application.service.InventoryAdjustmentService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryAdjustmentController {

    private final InventoryAdjustmentService inventoryAdjustmentService;

    public InventoryAdjustmentController(
            InventoryAdjustmentService inventoryAdjustmentService) {

        this.inventoryAdjustmentService = inventoryAdjustmentService;
    }

    @PostMapping("/adjust")
    public ResponseEntity<Map<String, Object>> adjustInventory(
            @Valid @RequestBody AdjustInventoryRequest request) {

        Long inventoryUnitId =
                inventoryAdjustmentService.adjustInventory(request);

        return ResponseEntity.ok(
                Map.of(
                        "success", true,
                        "message", "Inventory adjusted successfully",
                        "inventoryUnitId", inventoryUnitId
                )
        );
    }
}