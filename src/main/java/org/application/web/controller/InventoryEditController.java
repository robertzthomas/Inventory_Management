package org.application.web.controller;

import jakarta.validation.Valid;
import org.application.dto.EditInventoryRequest;
import org.application.dto.InventoryEditDto;
import org.application.service.InventoryEditService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class InventoryEditController {

    private final InventoryEditService edits;

    public InventoryEditController(InventoryEditService edits) {
        this.edits = edits;
    }

    @GetMapping("/api/inventory/units/{id}/edit")
    public InventoryEditDto get(@PathVariable long id) {
        return edits.get(id);
    }

    @PutMapping("/api/inventory/units/{id}")
    public Map<String, Long> edit(@PathVariable long id, @Valid @RequestBody EditInventoryRequest request) {
        return Map.of("inventoryUnitId", edits.edit(id, request));
    }
}
