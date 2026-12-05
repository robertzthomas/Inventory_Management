package org.application.dto;

import java.math.BigDecimal;

public record OnHandRow(
        String warehouseCode,
        String warehouseName,
        String locationCode,
        String locationName,
        String sku,
        String product,
        String unitOfMeasure,
        BigDecimal quantity,
        BigDecimal weight,
        Integer palletCount
) {
}
