package com.dev.HiddenBATHAuto.service.analytics;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Internal bridge: existing services retain ownership of classification and aggregation. */
public record AnnualComparisonData(LocalDate firstRecordedDate, List<Item> items,
        Function<List<Item>, Map<String, Long>> aggregate) {
    public record Group(String key, String label) {}
    public record Item(int ordinal, long id, LocalDate date, Map<String, Group> groups, Map<String, Object> detail) {}

    public static Group group(String label, String... keyParts) {
        StringBuilder key = new StringBuilder();
        for (String part : keyParts) {
            String value = part == null ? "" : part;
            key.append(value.length()).append(':').append(value);
        }
        return new Group(Base64.getUrlEncoder().withoutPadding().encodeToString(key.toString().getBytes(StandardCharsets.UTF_8)), label);
    }
}
