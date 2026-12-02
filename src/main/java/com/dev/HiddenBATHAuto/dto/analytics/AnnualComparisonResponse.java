package com.dev.HiddenBATHAuto.dto.analytics;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import com.dev.HiddenBATHAuto.service.analytics.AnnualComparisonData.Group;

public record AnnualComparisonResponse(String snapshotId, String domain, String title, String generatedAt,
        AnnualComparisonRequest request, Metric metric, LocalDate firstRecordedDate,
        List<YearValue> totals, Change totalChange, List<Month> months, List<Row> rows, List<Row> leaders, int totalRows, int page, int size,
        List<Scope> scopes, List<String> warnings) {
    public record Metric(String code, String key, String label, String unit, String help) {}
    public record YearValue(int year, Long value, String state, long records, LocalDate fromDate, LocalDate toDate) {}
    public record Change(Long difference, BigDecimal percent, String state) {}
    public record Month(int month, List<YearValue> values, Change change) {}
    public record Row(Group group, List<YearValue> values, Change change) {}
    public record Scope(String dimension, String key, String label) {}
    public record DetailRequest(String snapshotId, int year, int month, int page, int size, String groupKey) {}
    public record Details(List<Map<String, Object>> rows, long totalRows, int page, int size, Long totalValue,
            Metric metric, LocalDate fromDate, LocalDate toDate, String note) {}
}
