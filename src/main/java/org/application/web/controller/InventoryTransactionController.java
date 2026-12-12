package org.application.web.controller;

import org.application.dto.InventoryAdjustmentDto;
import org.application.dto.InventoryTransactionDto;
import org.application.dto.InventoryTransactionLineDto;

import org.application.enums.InventoryTransactionType;
import org.application.service.InventoryTransactionService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/inventory/transactions")
public class InventoryTransactionController {

    private static final int MAX_PAGE_SIZE = 100;

    private final InventoryTransactionService transactionService;

    public InventoryTransactionController(
            InventoryTransactionService transactionService) {

        this.transactionService = transactionService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getTransactions(
            @RequestParam(name = "type", required = false)
            InventoryTransactionType transactionType,

            @RequestParam(required = false) Long warehouseId,

            @RequestParam(name = "page", defaultValue = "0")
            int page,

            @RequestParam(name = "size", defaultValue = "25")
            int size) {

        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page number cannot be negative"
            );
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and "
                            + MAX_PAGE_SIZE
            );
        }

        Pageable pageable = PageRequest.of(page, size);

        Page<InventoryTransactionDto> transactions =
                transactionService.getTransactions(
                        transactionType,
                        warehouseId,
                        pageable
                );

        return ResponseEntity.ok(Map.of(
                "content", transactions.getContent(),
                "page", transactions.getNumber(),
                "size", transactions.getSize(),
                "totalElements", transactions.getTotalElements(),
                "totalPages", transactions.getTotalPages(),
                "first", transactions.isFirst(),
                "last", transactions.isLast()
        ));
    }

    @GetMapping("/{transactionId}")
    public ResponseEntity<InventoryTransactionDto> getTransaction(
            @PathVariable("transactionId") Long transactionId) {

        return ResponseEntity.ok(
                transactionService.getTransaction(transactionId)
        );
    }

    @GetMapping("/{transactionId}/lines")
    public ResponseEntity<List<InventoryTransactionLineDto>>
    getTransactionLines(
            @PathVariable("transactionId")
            Long transactionId) {

        return ResponseEntity.ok(
                transactionService.getTransactionLines(
                        transactionId
                )
        );
    }

    @GetMapping("/lines/{transactionLineId}/adjustment")
    public ResponseEntity<InventoryAdjustmentDto> getAdjustment(
            @PathVariable("transactionLineId")
            Long transactionLineId) {

        return ResponseEntity.ok(
                transactionService.getAdjustment(
                        transactionLineId
                )
        );
    }
}