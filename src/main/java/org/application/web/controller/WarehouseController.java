package org.application.web.controller;

import jakarta.validation.Valid;
import org.application.dto.CreateWarehouseRequest;
import org.application.dto.UpdateWarehouseRequest;
import org.application.dto.WarehouseDto;
import org.application.service.WarehouseService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/warehouses")
public class WarehouseController {

    private final WarehouseService warehouseService;

    public WarehouseController(WarehouseService warehouseService) {
        this.warehouseService = warehouseService;
    }

    @GetMapping
    public List<WarehouseDto> getWarehouses(@RequestParam(required = false) Long warehouseId) {
        return warehouseService.getWarehouses(warehouseId);
    }

    @GetMapping("/{warehouseId}")
    public WarehouseDto getWarehouse(@PathVariable Long warehouseId) {
        return warehouseService.getWarehouse(warehouseId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WarehouseDto createWarehouse(@Valid @RequestBody CreateWarehouseRequest request) {
        return warehouseService.createWarehouse(request);
    }

    @PutMapping("/{warehouseId}")
    public WarehouseDto updateWarehouse(
            @PathVariable Long warehouseId,
            @Valid @RequestBody UpdateWarehouseRequest request) {
        return warehouseService.updateWarehouse(warehouseId, request);
    }

    @PatchMapping("/{warehouseId}/activate")
    public WarehouseDto activateWarehouse(@PathVariable Long warehouseId) {
        return warehouseService.activateWarehouse(warehouseId);
    }

    @PatchMapping("/{warehouseId}/deactivate")
    public WarehouseDto deactivateWarehouse(@PathVariable Long warehouseId) {
        return warehouseService.deactivateWarehouse(warehouseId);
    }
}
