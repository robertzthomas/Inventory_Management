package org.application.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InventoryTransactionLineDto(

        Long id,
        Long transactionId,

        Long inventoryUnitId,
        String palletNumber,
        String productName,

        Long fromLocationId,
        String fromLocationName,
        String fromLocationCode,

        Long toLocationId,
        String toLocationName,
        String toLocationCode,

        BigDecimal quantity,
        BigDecimal weight,

        String notes,

        LocalDateTime createdAt

) {
}