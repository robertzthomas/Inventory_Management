package org.application.dto;

import java.math.BigDecimal;

public record InventoryLocationStock(
        long warehouseId, Long locationId, long onHand, long available, BigDecimal weight, BigDecimal availableWeight
) {
}
