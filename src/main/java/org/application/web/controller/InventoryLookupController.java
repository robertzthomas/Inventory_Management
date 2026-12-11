package org.application.web.controller;

import org.application.dto.InventoryUnitDto;
import org.application.service.InventoryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InventoryLookupController {

    private final InventoryService inventory;

    public InventoryLookupController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/api/inventory/lookup")
    public ResponseEntity<InventoryUnitDto> lookup(@RequestParam String labelCode, @RequestParam(required = false) Long warehouseId) {
        return ResponseEntity.of(inventory.lookupLabel(labelCode, warehouseId));
    }
}
