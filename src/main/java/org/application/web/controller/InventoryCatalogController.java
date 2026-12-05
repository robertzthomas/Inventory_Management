package org.application.web.controller;

import org.application.dto.InventoryCatalogDto;
import org.application.service.InventoryCatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InventoryCatalogController {

    private final InventoryCatalogService inventoryCatalogService;

    public InventoryCatalogController(InventoryCatalogService inventoryCatalogService) {
        this.inventoryCatalogService = inventoryCatalogService;
    }

    @GetMapping("/api/inventory/catalog")
    public InventoryCatalogDto getInventoryCatalog() {
        return inventoryCatalogService.getInventoryCatalog();
    }
}
