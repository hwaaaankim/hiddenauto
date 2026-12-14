package com.dev.HiddenBATHAuto.service.analytics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.dev.HiddenBATHAuto.dto.analytics.AnalyticsMetric;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonRequest;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonResponse;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonResponse.*;
import com.dev.HiddenBATHAuto.dto.analytics.AsAnalyticsMetric;
import com.dev.HiddenBATHAuto.service.analytics.AnnualComparisonData.Item;

@Service
public class AnnualComparisonService {
    public static final int MAX_YEARS = 10;
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private final AnalyticsService sales;
    private final AsAnalyticsService as;
    private final Clock clock;
    private final LinkedHashMap<String, Snapshot> snapshots = new LinkedHashMap<>();
    private static final long MAX_SNAPSHOT_VALUES = 600_000L;
    private static final Duration SNAPSHOT_TTL = Duration.ofMinutes(15);
    private record Window(LocalDate from, LocalDate to) {}
    private record Snapshot(long owner, String domain, AnnualComparisonResponse full, Instant expiresAt) {}

    @Autowired
    public AnnualComparisonService(AnalyticsService sales, AsAnalyticsService as) {
        this(sales, as, Clock.system(ZONE));
    }
    AnnualComparisonService(AnalyticsService sales, AsAnalyticsService as, Clock clock) {
        this.sales = sales; this.as = as; this.clock = clock;
    }
    public static List<String> dimensions(String domain) {
        return "SALES".equals(domain) ? List.of("COMPANY", "CATEGORY", "SERIES", "PRODUCT", "COLOR")
                : List.of("COMPANY", "CATEGORY", "REASON", "HANDLER");
    }
    public List<Metric> metrics(String domain) {
        if ("SALES".equals(domain)) return java.util.Arrays.stream(AnalyticsMetric.values())
                .map(m -> new Metric(m.name(), m.key(), m.label(), m.unit(), m.help())).toList();
        return java.util.Arrays.stream(AsAnalyticsMetric.values())
                .map(m -> new Metric(m.name(), m.key(), m.label(), m.unit(), m.help())).toList();
    }
    public Map<String, Object> options(String domain) {
        int year = LocalDate.now(clock).getYear();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("maxYears", MAX_YEARS); result.put("currentYear", year); result.put("today", LocalDate.now(clock));
        result.put("dimensions", dimensions(domain)); result.put("metrics", metrics(domain));
        if ("AS".equals(domain)) { result.put("catalog", as.catalog()); result.put("handlers", as.handlerOptions()); }
        return result;
    }
    private ResponseStatusException bad(String text) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, text); }
    private void allowed(String value, List<String> values, String label) {
        if (value == null || !values.contains(value)) throw bad(label + "을 확인해 주세요.");
    }
    AnnualComparisonRequest normalize(AnnualComparisonRequest input, String domain) {
        if (input == null) throw bad("연간 비교 조건이 필요합니다.");
        AnnualComparisonRequest r = input.copy();
        int currentYear = LocalDate.now(clock).getYear();
        if (r.getYears() == null || r.getYears().isEmpty()) r.setYears(List.of(currentYear, currentYear - 1));
        if (r.getYears().size() > MAX_YEARS || r.getYears().stream().anyMatch(y -> y == null || y < 1000 || y > currentYear)
                || r.getYears().stream().distinct().count() != r.getYears().size()) throw bad("비교 연도는 중복 없이 현재까지의 연도 중 최대 " + MAX_YEARS + "개를 선택해 주세요.");
        if (r.getBaseYear() == null) r.setBaseYear(r.getYears().stream().max(Integer::compare).orElseThrow());
        if (!r.getYears().contains(r.getBaseYear())) throw bad("기준 연도는 선택한 비교 연도 중에서 골라 주세요.");
        if (r.getYears().size() == 1) r.setComparisonYear(null);
        else {
            if (r.getComparisonYear() == null) r.setComparisonYear(r.getYears().stream().filter(y -> !y.equals(r.getBaseYear())).max(Integer::compare).orElseThrow());
            if (!r.getYears().contains(r.getComparisonYear()) || r.getBaseYear().equals(r.getComparisonYear())) throw bad("증감 비교 연도는 기준 연도와 다른 선택 연도에서 골라 주세요.");
        }
        List<Integer> years = new ArrayList<>(); years.add(r.getBaseYear());
        if (r.getComparisonYear() != null) years.add(r.getComparisonYear());
        r.getYears().stream().filter(y -> !years.contains(y)).sorted(Comparator.reverseOrder()).forEach(years::add);
        r.setYears(List.copyOf(years));
        allowed(r.getView(), List.of("MONTHLY", "ANNUAL"), "보기");
        allowed(r.getPeriodMode(), List.of("FULL_YEAR", "CLOSED_MONTHS", "SAME_DAY", "MONTH_RANGE"), "비교 기간");
        if (r.getFromMonth() < 1 || r.getToMonth() > 12 || r.getFromMonth() > r.getToMonth()) throw bad("월 범위는 1~12월에서 시작 월이 종료 월보다 늦지 않게 선택해 주세요.");
        if (r.getSelectedMonth() < 0 || r.getSelectedMonth() > 12) throw bad("상세 조회 월을 확인해 주세요.");
        allowed(r.getDimension(), dimensions(domain), "비교 대상");
        allowed(r.getSort(), List.of("VALUE_DESC", "VALUE_ASC", "CHANGE_DESC", "CHANGE_ASC", "LABEL_ASC"), "정렬");
        if (r.getMetric() == null) r.setMetric("SALES".equals(domain) ? "SALES" : "AS_COUNT");
        if (metrics(domain).stream().noneMatch(m -> m.code().equals(r.getMetric()))) throw bad("해당 분석의 지표를 선택해 주세요.");
        if (r.getCompanyKeyword() == null) r.setCompanyKeyword("");
        r.setCompanyKeyword(r.getCompanyKeyword().trim());
        if (r.getCompanyKeyword().length() > 100) throw bad("업체 검색어는 100자까지 입력해 주세요.");
        if (r.getScopes() == null) r.setScopes(Map.of());
        if (r.getScopes().size() > 5 || !dimensions(domain).containsAll(r.getScopes().keySet())
                || r.getScopes().values().stream().anyMatch(v -> v == null || v.length() > 8000)) throw bad("상세 조회 범위를 확인해 주세요.");
        r.setScopes(java.util.Collections.unmodifiableMap(new LinkedHashMap<>(r.getScopes())));
        if (r.getPage() < 0 || !List.of(25, 50, 100).contains(r.getSize())) throw bad("페이지와 페이지 크기를 확인해 주세요.");
        // Domain-specific validation is also performed by the original analytics service.
        return r;
    }
    private Window window(AnnualComparisonRequest r, int year) {
        LocalDate today = LocalDate.now(clock);
        int fromMonth = "MONTH_RANGE".equals(r.getPeriodMode()) ? r.getFromMonth() : 1;
        int endMonth = switch (r.getPeriodMode()) {
            case "CLOSED_MONTHS" -> today.getMonthValue() - 1;
            case "SAME_DAY" -> today.getMonthValue();
            case "MONTH_RANGE" -> r.getToMonth();
            default -> 12;
        };
        if (endMonth == 0) return new Window(null, null);
        LocalDate from = LocalDate.of(year, fromMonth, 1);
        YearMonth lastMonth = YearMonth.of(year, endMonth);
        LocalDate to = "SAME_DAY".equals(r.getPeriodMode())
                ? lastMonth.atDay(Math.min(today.getDayOfMonth(), lastMonth.lengthOfMonth())) : lastMonth.atEndOfMonth();
        if (year == today.getYear() && to.isAfter(today)) to = today;
        if (r.getSelectedMonth() > 0) {
            YearMonth selected = YearMonth.of(year, r.getSelectedMonth());
            if (from.isBefore(selected.atDay(1))) from = selected.atDay(1);
            if (to.isAfter(selected.atEndOfMonth())) to = selected.atEndOfMonth();
        }
        return from.isAfter(to) ? new Window(null, null) : new Window(from, to);
    }
    private AnnualComparisonData load(String domain, AnnualComparisonRequest r, LocalDate from, LocalDate to, boolean detail) {
        return "SALES".equals(domain) ? sales.annualSource(r, from, to, detail) : as.annualSource(r, from, to, detail);
    }
    private Predicate<Item> scope(AnnualComparisonRequest r) {
        return item -> r.getScopes().entrySet().stream().allMatch(s -> item.groups().containsKey(s.getKey())
                && item.groups().get(s.getKey()).key().equals(s.getValue()));
    }
    private List<Item> within(List<Item> items, Window w) {
        return w.from == null ? List.of() : items.stream().filter(i -> !i.date().isBefore(w.from) && !i.date().isAfter(w.to)).toList();
    }
    private YearValue value(AnnualComparisonData data, List<Item> items, Metric metric, int year, Window w, String emptyState) {
        if (w.from == null) return new YearValue(year, null, emptyState, 0, null, null);
        if (data.firstRecordedDate() == null || w.to.isBefore(data.firstRecordedDate()))
            return new YearValue(year, null, "NO_DATA", 0, w.from, w.to);
        String state = w.from.isBefore(data.firstRecordedDate()) ? "PARTIAL_DATA"
                : w.to.getDayOfMonth() < w.to.lengthOfMonth() ? "PARTIAL_PERIOD" : "OK";
        return new YearValue(year, items.isEmpty() ? 0L : data.aggregate().apply(items).getOrDefault(metric.key(), 0L), state, items.size(), w.from, w.to);
    }
    static Change change(List<YearValue> values) {
        if (values.size() < 2) return new Change(null, null, "NO_COMPARISON");
        YearValue current = values.get(0), previous = values.get(1);
        if (current.value() == null || previous.value() == null || "PARTIAL_DATA".equals(current.state()) || "PARTIAL_DATA".equals(previous.state()))
            return new Change(null, null, "UNAVAILABLE");
        if (!Objects.equals(current.fromDate().getMonthValue(), previous.fromDate().getMonthValue())
                || current.toDate().getMonthValue() != previous.toDate().getMonthValue()
                || current.toDate().getDayOfMonth() != previous.toDate().getDayOfMonth()
                    && !(current.toDate().getDayOfMonth() == current.toDate().lengthOfMonth()
                    && previous.toDate().getDayOfMonth() == previous.toDate().lengthOfMonth())) return new Change(null, null, "UNEQUAL_PERIOD");
        long difference = Math.subtractExact(current.value(), previous.value());
        if (previous.value() == 0) return new Change(difference, null, current.value() > 0 ? "NEW" : current.value() < 0 ? "NEGATIVE" : "ZERO");
        if (previous.value() < 0) return new Change(difference, null, "NEGATIVE_BASE");
        return new Change(difference, BigDecimal.valueOf(difference).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previous.value()), 2, RoundingMode.HALF_UP), "OK");
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AnnualComparisonResponse query(String domain, long owner, AnnualComparisonRequest input) {
        return queryInternal(domain,owner,input,true);
    }
    /** Independent drill-down: never evicts the main page's export/paging snapshot. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AnnualComparisonResponse explore(String domain, AnnualComparisonRequest input) {
        if (input == null || !("CATEGORY".equals(input.getDimension()) || ("SALES".equals(domain) ? "SERIES" : "REASON").equals(input.getDimension())))
            throw bad("상세 비교의 대분류·시리즈·사례를 확인해 주세요.");
        return queryInternal(domain,0,input,false);
    }
    private AnnualComparisonResponse queryInternal(String domain,long owner,AnnualComparisonRequest input,boolean retain) {
        AnnualComparisonRequest r = normalize(input, domain);
        Metric metric = metrics(domain).stream().filter(m -> m.code().equals(r.getMetric())).findFirst().orElseThrow();
        int minYear = r.getYears().stream().min(Integer::compare).orElseThrow(), maxYear = r.getYears().stream().max(Integer::compare).orElseThrow();
        AnnualComparisonData data = load(domain, r, LocalDate.of(minYear, 1, 1), LocalDate.of(maxYear, 12, 31), false);
        List<Item> scoped = data.items().stream().filter(scope(r)).toList();
        Map<Integer, Window> windows = new LinkedHashMap<>(); r.getYears().forEach(y -> windows.put(y, window(r, y)));
        Map<Integer, List<Item>> annualItems = new LinkedHashMap<>();
        windows.forEach((year, w) -> annualItems.put(year, within(scoped, w)));
        List<YearValue> totals = r.getYears().stream().map(y -> value(data, annualItems.get(y), metric, y, windows.get(y), "NO_PERIOD")).toList();
        List<Month> months = new ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            int selectedMonth = month;
            List<YearValue> values = new ArrayList<>();
            for (int year : r.getYears()) {
                Window annual = windows.get(year);
                LocalDate from = LocalDate.of(year, month, 1), to = YearMonth.of(year, month).atEndOfMonth();
                String empty = year == LocalDate.now(clock).getYear() && from.isAfter(LocalDate.now(clock)) ? "FUTURE" : "EXCLUDED";
                Window w = annual.from == null || to.isBefore(annual.from) || from.isAfter(annual.to) ? new Window(null, null)
                        : new Window(from.isBefore(annual.from) ? annual.from : from, to.isAfter(annual.to) ? annual.to : to);
                List<Item> bucket = annualItems.get(year).stream().filter(i -> i.date().getMonthValue() == selectedMonth).toList();
                values.add(value(data, bucket, metric, year, w, empty));
            }
            months.add(new Month(month, List.copyOf(values), change(values)));
        }
        Map<String, List<Item>> grouped = new LinkedHashMap<>();
        annualItems.values().forEach(list -> list.forEach(item -> grouped.computeIfAbsent(item.groups().get(r.getDimension()).key(), k -> new ArrayList<>()).add(item)));
        List<Row> allRows = new ArrayList<>();
        grouped.values().forEach(list -> {
            List<YearValue> values = r.getYears().stream().map(y -> value(data,
                    list.stream().filter(i -> i.date().getYear() == y).toList(), metric, y, windows.get(y), "NO_PERIOD")).toList();
            allRows.add(new Row(list.get(0).groups().get(r.getDimension()), values, change(values)));
        });
        Comparator<Row> sort = switch (r.getSort()) {
            case "LABEL_ASC" -> Comparator.comparing(row -> row.group().label());
            case "CHANGE_ASC" -> Comparator.comparing(row -> row.change().difference(), Comparator.nullsLast(Comparator.naturalOrder()));
            case "CHANGE_DESC" -> Comparator.comparing(row -> row.change().difference(), Comparator.nullsLast(Comparator.reverseOrder()));
            case "VALUE_ASC" -> Comparator.comparing(row -> row.values().get(0).value(), Comparator.nullsLast(Comparator.naturalOrder()));
            default -> Comparator.comparing(row -> row.values().get(0).value(), Comparator.nullsLast(Comparator.reverseOrder()));
        };
        allRows.sort(sort.thenComparing(row -> row.group().label()).thenComparing(row -> row.group().key()));
        List<Scope> scopes = new ArrayList<>();
        r.getScopes().forEach((dimension, key) -> scopes.add(new Scope(dimension, key,
                scoped.stream().findFirst().map(item -> item.groups().get(dimension).label()).orElse("이전 선택 범위"))));
        List<String> warnings = new ArrayList<>();
        warnings.add("매출은 발주일·AS는 신청일 기준입니다. 상태·비용·담당자는 현재 저장 상태로 집계하며 과거 마감 실적을 복원한 값은 아닙니다.");
        warnings.add("자료 없음은 실제 0과 구분합니다. 최초 등록일은 자료 완전성을 보증하지 않으며, 이전 기록이 없는 기간의 증감률은 계산하지 않습니다.");
        if ("SALES".equals(domain)) warnings.add("기존 상품 금액·부가세·생산대기·반품용·회수 기준을 그대로 사용합니다. 고유 현장건수와 Task 수의 연간 합계는 월별·업체별 값을 더하지 않고 원본 범위에서 중복을 다시 제거합니다.");
        else warnings.add("AS 1개 신청은 1건이며 0원은 무상·미정입니다. 대분류·선택 사유 분류와 미분류 처리는 기존 AS 분석 기준을 그대로 사용합니다.");
        if (totals.stream().anyMatch(v -> "PARTIAL_DATA".equals(v.state()))) warnings.add("일부 비교 기간은 최초 등록일 이전을 포함합니다. 등록된 값은 표시하되 자료 범위가 다른 기간의 증감률은 제공하지 않습니다.");
        if (r.getComparisonYear() != null) warnings.add("증감·증감률은 기준 " + r.getBaseYear() + "년과 비교 " + r.getComparisonYear() + "년을 비교합니다. 다른 선택 연도는 추이 확인용이며 비교 연도는 직접 바꿀 수 있습니다.");
        if (allRows.size() > 50000) throw bad("비교 대상이 50,000개를 넘습니다. 업체나 분류를 좁혀 조회해 주세요.");
        String token = UUID.randomUUID().toString();
        String generated = LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + " KST";
        AnnualComparisonResponse full = new AnnualComparisonResponse(token, domain, "SALES".equals(domain) ? "연간 매출 비교" : "연간 AS 비교", generated,
                r.copy(), metric, data.firstRecordedDate(), totals, change(totals), List.copyOf(months), List.copyOf(allRows), List.copyOf(allRows.subList(0, Math.min(10, allRows.size()))), allRows.size(), 0, r.getSize(), List.copyOf(scopes), List.copyOf(warnings));
        if (!retain) return full;
        synchronized (snapshots) {
            prune();
            List<String> owned = snapshots.entrySet().stream().filter(e -> e.getValue().owner == owner).map(Map.Entry::getKey).toList();
            for (int i = 0; i <= owned.size() - 3; i++) snapshots.remove(owned.get(i));
            while (!snapshots.isEmpty() && (snapshots.size() >= 8 || snapshots.values().stream().mapToLong(s -> snapshotWeight(s.full)).sum() + snapshotWeight(full) > MAX_SNAPSHOT_VALUES))
                snapshots.remove(snapshots.keySet().iterator().next());
            snapshots.put(token, new Snapshot(owner, domain, full, clock.instant().plus(SNAPSHOT_TTL)));
        }
        return page(full, r.getPage(), r.getSize());
    }
    static long snapshotWeight(AnnualComparisonResponse full) { return ((long) full.totalRows() + 13) * full.request().getYears().size(); }
    private void prune() { snapshots.entrySet().removeIf(e -> !e.getValue().expiresAt.isAfter(clock.instant())); }
    public AnnualComparisonResponse snapshot(String domain, long owner, String token) {
        synchronized (snapshots) {
            prune(); Snapshot snapshot = snapshots.get(token);
            if (snapshot == null || snapshot.owner != owner || !snapshot.domain.equals(domain))
                throw new ResponseStatusException(HttpStatus.GONE, "조회 결과가 만료되었거나 현재 계정의 결과가 아닙니다. 다시 조회한 뒤 이용해 주세요.");
            return snapshot.full;
        }
    }
    public AnnualComparisonResponse page(String domain, long owner, String token, int page, int size) {
        return page(snapshot(domain, owner, token), page, size);
    }
    private AnnualComparisonResponse page(AnnualComparisonResponse full, int page, int size) {
        if (page < 0 || !List.of(25, 50, 100).contains(size)) throw bad("페이지를 확인해 주세요.");
        int lastPage = Math.max(0, (full.totalRows() - 1) / size), actualPage = Math.min(page, lastPage);
        int start = actualPage * size, end = Math.min(start + size, full.totalRows());
        return new AnnualComparisonResponse(full.snapshotId(), full.domain(), full.title(), full.generatedAt(), full.request().copy(), full.metric(), full.firstRecordedDate(),
                full.totals(), full.totalChange(), full.months(), full.rows().subList(start, end), full.leaders(), full.totalRows(), actualPage, size, full.scopes(), full.warnings());
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Details details(String domain, long owner, DetailRequest request) {
        if (request == null || request.page() < 0 || request.size() < 1 || request.size() > 100 || request.month() < 0 || request.month() > 12) throw bad("원본 상세 조건을 확인해 주세요.");
        AnnualComparisonResponse saved = snapshot(domain, owner, request.snapshotId());
        if (!saved.request().getYears().contains(request.year())) throw bad("조회한 연도 중에서 상세 연도를 선택해 주세요.");
        YearValue period = request.month() == 0 ? saved.totals().stream().filter(v -> v.year() == request.year()).findFirst().orElseThrow()
                : saved.months().get(request.month() - 1).values().stream().filter(v -> v.year() == request.year()).findFirst().orElseThrow();
        if (period.fromDate() == null || period.value() == null) return new Details(List.of(), 0, 0, request.size(), null, saved.metric(), period.fromDate(), period.toDate(), "해당 기간은 조회 범위 밖이거나 등록 자료가 없습니다.");
        AnnualComparisonRequest detailQuery = saved.request().copy();
        if (request.groupKey() != null) {
            if (saved.rows().stream().noneMatch(row -> row.group().key().equals(request.groupKey()))) throw bad("현재 비교 결과에 없는 대상입니다.");
            Map<String, String> scopes = new LinkedHashMap<>(detailQuery.getScopes());
            scopes.put(detailQuery.getDimension(), request.groupKey()); detailQuery.setScopes(scopes);
        }
        AnnualComparisonData data = load(domain, detailQuery, period.fromDate(), period.toDate(), true);
        List<Item> all = data.items().stream().filter(scope(detailQuery)).filter(i -> !i.date().isBefore(period.fromDate()) && !i.date().isAfter(period.toDate()))
                .sorted(Comparator.comparing(Item::date).reversed().thenComparing(Comparator.comparingLong(Item::id).reversed())).toList();
        int page = Math.min(request.page(), Math.max(0, (all.size() - 1) / request.size()));
        int start = page * request.size(), end = Math.min(start + request.size(), all.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Item item : all.subList(start, end)) {
            Map<String, Object> row = new LinkedHashMap<>(item.detail());
            row.put("metricValue", data.aggregate().apply(List.of(item)).getOrDefault(saved.metric().key(), 0L)); rows.add(row);
        }
        Long total = data.aggregate().apply(all).getOrDefault(saved.metric().key(), 0L);
        String note = "원본 상세는 열 때 현재 저장 상태를 다시 조회합니다. A4·엑셀은 화면 조회 시점의 비교 결과를 사용합니다. 원본 행별 고유 건수의 합은 전체 고유 합계와 다를 수 있습니다.";
        return new Details(rows, all.size(), page, request.size(), total, saved.metric(), period.fromDate(), period.toDate(), note);
    }
}
