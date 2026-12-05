package org.application.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InventoryEditDto(
        long id, LocalDateTime updatedAt, String unitNumber, String labelCode,
        long warehouseId, String warehouse, Long locationId, String location,
        long itemId, String item, long packagingTypeId, String packagingType,
        BigDecimal grossWeight, BigDecimal tareWeight, BigDecimal quantity, int packageCount
) {
}
