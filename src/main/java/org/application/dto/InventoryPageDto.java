package org.application.dto;

import java.util.List;

public record InventoryPageDto(List<InventoryUnitDto> rows, long total, int page, int totalPages, InventoryScopeDto stock) {
}
