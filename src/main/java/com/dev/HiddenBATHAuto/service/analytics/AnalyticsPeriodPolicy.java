package com.dev.HiddenBATHAuto.service.analytics;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Bound zero-filled time series without silently dropping empty periods. */
public final class AnalyticsPeriodPolicy {
    private AnalyticsPeriodPolicy() {}
    public static final long MAX_INTERVALS = 5000;

    public static void validate(LocalDate from, LocalDate to, String grouping) {
        if (from == null || to == null || "NONE".equals(grouping)) return;
        long count = switch (grouping) {
            case "MONTH" -> ChronoUnit.MONTHS.between(from.withDayOfMonth(1), to.withDayOfMonth(1)) + 1;
            case "WEEK" -> ChronoUnit.WEEKS.between(from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), to.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))) + 1;
            default -> ChronoUnit.DAYS.between(from, to) + 1;
        };
        String remedy = "MONTH".equals(grouping) ? "기간을 줄여 다시 조회해 주세요." : "WEEK".equals(grouping) ? "기간을 줄이거나 월별로 묶어 다시 조회해 주세요." : "기간을 줄이거나 주별·월별로 묶어 다시 조회해 주세요.";
        if (count > MAX_INTERVALS) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                String.format(Locale.US, "선택한 기간을 %s로 표시하면 %,d개 구간으로 최대 %,d개를 넘습니다. 빈 구간을 생략해 표시하지 않습니다. %s",
                        "MONTH".equals(grouping) ? "월별" : "WEEK".equals(grouping) ? "주별" : "일별", count, MAX_INTERVALS, remedy));
    }
}
