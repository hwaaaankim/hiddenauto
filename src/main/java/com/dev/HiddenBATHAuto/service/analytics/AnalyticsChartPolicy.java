package com.dev.HiddenBATHAuto.service.analytics;

/** Shared validation and palette for both analysis pages and their exports. */
public final class AnalyticsChartPolicy {
    public static final int MAX_METRICS = 8;
    private static final String[] COLORS = {
        "#2563eb", "#0d9488", "#d97706", "#9333ea",
        "#e11d48", "#475569", "#0284c7", "#65a30d"
    };

    private AnalyticsChartPolicy() {}

    public static String color(int index) {
        return COLORS[Math.floorMod(index, COLORS.length)];
    }
}
