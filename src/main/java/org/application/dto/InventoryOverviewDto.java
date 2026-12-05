package org.application.dto;

import java.math.BigDecimal;
import java.util.List;

public record InventoryOverviewDto(
        InventoryScopeDto stock, List<ProductWeight> products, long unassigned) {

    public record ProductWeight(String product, BigDecimal weight) {
    }
}
