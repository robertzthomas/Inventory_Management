package org.application.dto;

import java.math.BigDecimal;

public record InventoryScopeDto(long onHand, long available, BigDecimal weight, long products, long locations,
                                BigDecimal availableWeight, long availableProducts) {
}
