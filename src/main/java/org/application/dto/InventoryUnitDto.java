package org.application.dto;

import java.math.BigDecimal;

public record InventoryUnitDto(

        String id,
        String product,
        BigDecimal weight,
        String section,
        String position,
        String status,
        String date,

        Long inventoryUnitId,
        Long warehouseId,
        Long locationId,

        BigDecimal grossWeight,
        BigDecimal tareWeight,
        Integer packageCount,
        BigDecimal quantity,
        Long itemId,
        String sku,
        String warehouse

) {
}