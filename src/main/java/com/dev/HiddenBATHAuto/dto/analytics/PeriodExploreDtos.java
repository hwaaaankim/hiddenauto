package com.dev.HiddenBATHAuto.dto.analytics;
import java.util.List;
import java.util.Map;
public final class PeriodExploreDtos {
 private PeriodExploreDtos() {}
 public record Sales(AnalyticsDetailsDtos.Request source, Boolean standard, String category) {}
 public record As(AsAnalyticsResponse.DetailsRequest source, String category) {}
 public record Metric(String key,String label,String unit) {}
 public record Row(String label,String category,Boolean standard,Map<String,Long> values) {}
 public record Result(String title,List<Metric> metrics,List<Row> rows,Map<String,Long> totals) {}
}
