package org.application.web.controller;

import jakarta.validation.Valid;

import org.application.dto.MoveInventoryRequest;
import org.application.service.InventoryMovementService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryMovementController {

    private final InventoryMovementService inventoryMovementService;

    public InventoryMovementController(
            InventoryMovementService inventoryMovementService) {

        this.inventoryMovementService = inventoryMovementService;
    }

    @PostMapping("/move")
    public ResponseEntity<Map<String, Object>> moveInventory(
            @Valid @RequestBody MoveInventoryRequest request) {

        Long inventoryUnitId =
                inventoryMovementService.moveInventory(request);

        return ResponseEntity.ok(
                Map.of(
                        "success", true,
                        "message", "Inventory moved successfully",
                        "inventoryUnitId", inventoryUnitId
                )
        );
    }
}