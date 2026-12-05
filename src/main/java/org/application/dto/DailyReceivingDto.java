package org.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyReceivingDto(LocalDate date, String timeZone, long units, BigDecimal weight, long shipped, long moved, long adjusted) {
}
