package org.application.web.controller;

import jakarta.validation.Valid;

import org.application.dto.ReceiveInventoryRequest;
import org.application.dto.SupersackReceipt;
import org.application.service.InventoryReceivingService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryReceivingController {

    private final InventoryReceivingService inventoryReceivingService;

    public InventoryReceivingController(
            InventoryReceivingService inventoryReceivingService) {

        this.inventoryReceivingService = inventoryReceivingService;
    }

    @GetMapping("/receiving/receipts")
    public InventoryReceivingService.ReceiptDay receiptsToday(@RequestParam(required = false) Long warehouseId) {
        return inventoryReceivingService.receiptsToday(warehouseId);
    }

    @DeleteMapping("/receiving/receipts/{receiptLineId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReceipt(@PathVariable long receiptLineId) {
        inventoryReceivingService.voidReceipt(receiptLineId);
    }

    @PostMapping("/receive")
    public ResponseEntity<Map<String, Object>> receiveInventory(
            @Valid @RequestBody ReceiveInventoryRequest request) {

        return received(inventoryReceivingService.receiveInventory(request));
    }

    @PostMapping("/receive/supersacks")
    public ResponseEntity<Map<String, Object>> receiveSupersacks(@Valid @RequestBody SupersackReceipt request) {
        return received(inventoryReceivingService.receiveSupersacks(request));
    }

    private ResponseEntity<Map<String, Object>> received(Long inventoryUnitId) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of(
                        "success", true,
                        "message", "Inventory received successfully",
                        "inventoryUnitId", inventoryUnitId
                ));
    }
}