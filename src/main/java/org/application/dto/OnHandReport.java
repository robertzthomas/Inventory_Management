package org.application.dto;

import java.util.List;

public record OnHandReport(List<OnHandRow> rows, int page, int totalPages, long totalRows) {
}
