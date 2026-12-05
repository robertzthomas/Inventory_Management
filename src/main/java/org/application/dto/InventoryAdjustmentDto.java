package org.application.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InventoryAdjustmentDto(

        Long id,
        Long transactionLineId,

        BigDecimal previousGrossWeight,
        BigDecimal newGrossWeight,

        BigDecimal previousTareWeight,
        BigDecimal newTareWeight,

        BigDecimal previousNetWeight,
        BigDecimal newNetWeight,
        BigDecimal netWeightChange,

        BigDecimal previousQuantity,
        BigDecimal newQuantity,
        BigDecimal quantityChange,

        Integer previousPackageCount,
        Integer newPackageCount,
        Integer packageCountChange,

        String reason,
        String editDetails,

        LocalDateTime createdAt

) {
}