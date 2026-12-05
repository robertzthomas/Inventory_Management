package org.application.dto;

import java.time.LocalDateTime;

public record InventoryTransactionDto(

        Long id,

        Long warehouseId,
        String warehouseName,

        String transactionType,
        String referenceNumber,
        String notes,

        Long performedById,
        String performedByName,

        LocalDateTime transactionDate,
        LocalDateTime createdAt

) {
}