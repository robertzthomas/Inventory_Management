package org.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record WarehouseActivityReport(String warehouse, String timeZone, LocalDate today, List<Day> days, WeekComparison comparison) {

    public record Day(LocalDate date, Map<String, Long> operations, List<ProductFlow> productFlows) {
    }

    public record WeekComparison(Totals current, Totals previous) {
    }

    public record Totals(long inbound, long outbound) {
        public Totals add(String direction) {
            return "INBOUND".equals(direction) ? new Totals(inbound + 1, outbound) : new Totals(inbound, outbound + 1);
        }
    }

    public record ProductFlow(
            long itemId, String sku, String product, String unitOfMeasure, String direction,
            BigDecimal quantity, BigDecimal weight, long units
    ) {
        public ProductFlow plus(ProductFlow added) {
            return new ProductFlow(itemId, sku, product, unitOfMeasure, direction,
                    quantity.add(added.quantity), weight.add(added.weight), units + added.units);
        }
    }
}
