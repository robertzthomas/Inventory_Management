package org.application.web.controller;

import jakarta.validation.Valid;
import org.application.dto.BulkInventoryRequest;
import org.application.service.BulkInventoryService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class BulkInventoryController {

    private final BulkInventoryService bulkInventory;

    public BulkInventoryController(BulkInventoryService bulkInventory) {
        this.bulkInventory = bulkInventory;
    }

    @PostMapping("/api/inventory/bulk")
    public Map<String, Integer> update(@Valid @RequestBody BulkInventoryRequest request) {
        return Map.of("updated", bulkInventory.execute(request));
    }
}
