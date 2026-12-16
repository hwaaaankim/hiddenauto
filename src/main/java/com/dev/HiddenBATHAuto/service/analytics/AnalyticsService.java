package com.dev.HiddenBATHAuto.service.analytics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.TreeMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.dev.HiddenBATHAuto.dto.analytics.AnalyticsQueryRequest;
import com.dev.HiddenBATHAuto.dto.analytics.AnalyticsOrderRow;
import com.dev.HiddenBATHAuto.dto.analytics.AnalyticsMetric;
import com.dev.HiddenBATHAuto.dto.analytics.AnalyticsDetailsDtos;
import com.dev.HiddenBATHAuto.dto.analytics.PeriodExploreDtos;
import com.dev.HiddenBATHAuto.dto.analytics.AnalyticsQueryResponse;
import com.dev.HiddenBATHAuto.dto.analytics.ProductOptionNormalized;
import com.dev.HiddenBATHAuto.model.task.Order;
import com.dev.HiddenBATHAuto.model.task.OrderItem;
import com.dev.HiddenBATHAuto.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.repository.analytics.AnalyticsOrderRepository;
import com.dev.HiddenBATHAuto.utils.KoreanAdministrativeRegionNormalizer;
import com.dev.HiddenBATHAuto.utils.ProductOptionJsonParser;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsService {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(AnalyticsService.class);
    private final AnalyticsOrderRepository analyticsOrderRepository;
    private final ProductOptionJsonParser optionJsonParser;
    private static final List<String> DEFAULT_METRICS = List.of("SITE_DELIVERY_COUNT", "TASK_COUNT", "QTY", "SALES", "PENDING_SALES", "SALES_INCLUDING_PENDING", "SUPPLY_AMOUNT", "VAT_AMOUNT");
    private static final String BASIS = "발주일 기준 · 일반 매출은 생산완료·출고완료·배송완료만 반영 · 생산대기 금액 및 대기 포함 총액 별도 · 회수·조정도 동일 상태 기준 · 공급가액+부가세=상품 금액 · 배송·포장비 및 취소 제외 · 건수·수량은 생산대기 포함";

    public AnalyticsQueryResponse query(AnalyticsQueryRequest request) {
        return queryInternal(request, false);
    }

    public AnalyticsQueryResponse queryForExportBundle(AnalyticsQueryRequest request) {
        return queryInternal(request, true);
    }

    private AnalyticsQueryResponse queryInternal(AnalyticsQueryRequest input, boolean export) {
        long started=System.nanoTime();
        AnalyticsQueryRequest req = normalize(input, export);
        List<Atom> atoms = loadAtoms(req);
        List<Map<String, Object>> rows = !"NONE".equals(req.getDeliveryView()) ? deliveryRows(atoms, req) : !"NONE".equals(req.getTimeGrouping()) ? timeRows(atoms, req) : req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.COMPANY
                ? companyRows(atoms, req) : productRows(atoms, req);
        sortRows(rows, req);
        for (int i = 0; i < rows.size(); i++) rows.get(i).put("rank", i + 1);
        int start = export ? 0 : (int) Math.min((long) req.getPage() * req.getSize(), rows.size());
        int end = export ? rows.size() : Math.min(start + req.getSize(), rows.size());
        Totals total = totals(atoms);
        long missingCategory = atoms.stream().filter(a -> text(a.norm.getTop()).isEmpty()).count();
        List<String> warnings = new ArrayList<>();
        if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.PRODUCT) {
            var b = req.getProductBreakdown();
            if ((b.isIncludeStandard() && "SERIES".equals(b.getStandardLevel()))
                    || (b.isIncludeNonStandard() && "SERIES".equals(b.getNonStandardLevel()))) {
                long missing = atoms.stream().filter(a -> "SERIES".equals(a.order.isStandard()
                        ? b.getStandardLevel() : b.getNonStandardLevel()) && missingSeries(a.norm)).count();
                warnings.add("발주 당시 제품시리즈 이름으로 집계합니다. 숫자 ID가 있으면 구분하며, 이전 발주에는 중분류명이 포함될 수 있습니다."
                        + (missing > 0 ? " 시리즈 이름 미등록 " + missing + "건도 합계에 포함했습니다." : ""));
            }
        }
        long emptyRows=atoms.stream().filter(a->a.order.getQuantity()==0&&a.sales==0).count();
        if(emptyRows>0)warnings.add(String.format(Locale.US,"수량과 상품 금액이 모두 0인 품목 %,d건이 있습니다. 전체 건수에는 포함하지만 수량·금액 합계에는 영향을 주지 않습니다. 상세에서 확인할 수 있습니다.",emptyRows));
        long adjustments=total.values.get("adjustmentOrderCount")-emptyRows;
        if(adjustments>0)warnings.add(String.format(Locale.US,"수량 0의 금액 행 또는 양수 수량·음수 금액인 기타 조정 품목 %,d건이 있습니다. 저장 부호를 유지하고 생산 상태에 따라 일반 매출과 대기 금액으로 분리했습니다.",adjustments));
        long unknownStatus=atoms.stream().filter(a->a.order.getStatus()==null).count();
        if(unknownStatus>0)warnings.add(String.format(Locale.US,"상태 미등록 품목 %,d건은 생산완료 여부를 확인할 수 없어 일반 매출에서 제외하고 생산대기 금액에 포함했습니다. 상세의 상태를 확인해 주세요.",unknownStatus));
        if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.PRODUCT && missingCategory > 0)
            warnings.add("분류 정보가 없는 품목 " + missingCategory + "건도 ‘분류 정보 없음’에 포함하여 집계했습니다.");
        if (req.getMetrics().contains("SITE_DELIVERY_COUNT")) warnings.add("현장건수는 출고일·실제 배송지·배송수단·담당자가 같은 현장배송 주문을 묶은 수입니다. 업체·제품·발주기간별 행에 같은 현장이 중복될 수 있어 전체 합계와 그래프 순위는 원본에서 다시 계산합니다. 모든 배송수단의 주문건수·순수량은 별도입니다.");
        long unresolved=total.values.get("siteUnresolvedOrderCount");
        if (unresolved>0) warnings.add(String.format(Locale.US,"현장배송 %,d개 주문은 출고일·실제 배송지·배송수단 식별정보·담당자 중 확인할 항목이 있어 현장건수에서 제외했습니다. 주문건수·순수량에는 포함하며 상세의 ‘현장 집계 확인필요’에서 부족한 항목을 확인해 주세요.",unresolved));
        if (req.getMetrics().contains("TASK_GROUP_COUNT")) warnings.add("Task 수는 각 조회 범위에서 중복을 제거합니다. 같은 Task가 여러 제품·배송수단·담당자 행에 걸치면 행별 Task 수를 더한 값과 전체 합계가 다를 수 있습니다. 전체 합계가 실제 고유 Task 수입니다.");
        if (!"NONE".equals(req.getDeliveryView()) || !"ALL".equals(req.getDeliveryHandler())) {
            warnings.add("수단별 상세의 주문건수는 Order 기준이며 현장건수와 다릅니다. 담당자는 현재 배정 기준이고 재배정 시 현장 묶음도 바뀝니다. 조회 기간은 발주일, 현장 묶음의 날짜는 현재 출고일입니다.");
            long unassigned = atoms.stream().filter(a -> a.delivery.handled() && "UNASSIGNED".equals(AnalyticsDeliveryPolicy.handlerKey(a.order))).count();
            if (unassigned > 0) warnings.add(String.format(Locale.US,"직배송·현장배송 중 담당자 미지정 %,d건도 누락 없이 ‘배송 담당자 미지정’으로 집계했습니다.",unassigned));
        }
        if (("HANDLER".equals(req.getDeliveryView()) || !"ALL".equals(req.getDeliveryHandler())) && atoms.isEmpty() && !"ALL".equals(req.getDeliveryMethod()) && deliveryOptions().stream().noneMatch(d->req.getDeliveryMethod().equals(d.get("value")) && "true".equals(d.get("handled")))) warnings.add("선택한 배송수단은 배송 담당자 분석 대상이 아닙니다. 담당자별 보기·담당자 필터는 직배송·현장배송만 포함하므로 배송수단 필터를 ‘전체’ 또는 직배송·현장배송으로 바꾸어 주세요.");
        var response=AnalyticsQueryResponse.builder()
                .columns(columns(req)).rows(new ArrayList<>(rows.subList(start, end))).totalRows(rows.size())
                .meta(meta(req)).summary(summary(atoms, req)).chart(chart(rows, req, atoms, export))
                .totals(AnalyticsQueryResponse.Totals.builder().sales(total.sales).taskCount(total.count).qty(total.qty)
                        .metrics(total.values).build())
                .warnings(warnings).build();
        long elapsed=(System.nanoTime()-started)/1_000_000;
        if(elapsed>=1000)LOG.info("analytics-query elapsedMs={} selectedOrders={} resultRows={} export={}",elapsed,atoms.size(),rows.size(),export);else LOG.debug("analytics-query elapsedMs={} selectedOrders={} resultRows={} export={}",elapsed,atoms.size(),rows.size(),export);
        return response;
    }

    private List<Atom> loadAtoms(AnalyticsQueryRequest req) { return loadAtoms(req,null); }
    private Long scopeId(String value) {
        if(value==null||"UNASSIGNED".equals(value))return null;
        try{return Long.valueOf(value);}catch(NumberFormatException exception){throw bad("배송수단·담당자 번호의 범위를 확인해 주세요.");}
    }
    private List<Atom> loadAtoms(AnalyticsQueryRequest req,AnalyticsDetailsDtos.Scope scope) {
        LocalDateTime from = req.getFromDate() == null ? null : req.getFromDate().atStartOfDay();
        LocalDateTime to = req.getToDate() == null ? null : req.getToDate().plusDays(1).atStartOfDay();
        long started=System.nanoTime();
        boolean companyFiltered=scope!=null&&"COMPANY".equals(scope.getMode());
        String method=scope!=null&&scope.getDeliveryMethod()!=null?scope.getDeliveryMethod():"ALL".equals(req.getDeliveryMethod())?null:req.getDeliveryMethod();
        String handler=scope!=null&&scope.getDeliveryHandler()!=null?scope.getDeliveryHandler():"ALL".equals(req.getDeliveryHandler())?null:req.getDeliveryHandler();
        List<AnalyticsOrderRow> source=analyticsOrderRepository.findRowsForAnalytics(from,to,OrderStatus.CANCELED,
                companyFiltered,companyFiltered?scope.getCompanyId():null,method!=null,scopeId(method),handler!=null,scopeId(handler));
        long readFinished=System.nanoTime();
        Map<Long,AnalyticsOrderRow> unique=new LinkedHashMap<>();
        for(var row:source)if(row!=null&&row.id()!=null)unique.putIfAbsent(row.id(),row);
        var deliveryClasses=new java.util.HashMap<MethodKey,AnalyticsDeliveryPolicy.Classification>();
        List<Atom> atoms = new ArrayList<>();
        for(var row:unique.values()) {
            Order order=row.toOrder();
            var methodKey=new MethodKey(row.methodId(),row.methodName());
            var delivery=deliveryClasses.computeIfAbsent(methodKey,ignored->AnalyticsDeliveryPolicy.classify(order.getDeliveryMethod()));
            LocalDateTime date = order.getCreatedAt();
            if (date == null || order.getStatus() == OrderStatus.CANCELED
                    || from != null && date.isBefore(from) || to != null && !date.isBefore(to)) continue;
            if (!matchesHours(date, req.getHourRanges())) continue;
            if (!"ALL".equals(req.getDeliveryMethod()) && !deliveryKey(order).equals(req.getDeliveryMethod())) continue;
            if (("HANDLER".equals(req.getDeliveryView()) || !"ALL".equals(req.getDeliveryHandler())) && !delivery.handled()) continue;
            if (!"ALL".equals(req.getDeliveryHandler()) && !req.getDeliveryHandler().equals(AnalyticsDeliveryPolicy.handlerKey(order))) continue;
            CompanyInfo company=row.companyId()==null?null:new CompanyInfo(row.companyId(),row.companyName(),row.companyProvince(),row.companyCity(),row.companyDistrict());
            if (!matchesAddress(company, req.getAddressFilter())) continue;
            if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.PRODUCT) {
                var breakdown = req.getProductBreakdown();
                if (order.isStandard() ? !breakdown.isIncludeStandard() : !breakdown.isIncludeNonStandard()) continue;
            }
            OrderItem item = order.getOrderItem();
            ProductOptionNormalized norm = optionJsonParser.parse(order.isStandard(), item == null ? null : item.getOptionJson());
            if (norm.getProduct() == null && item != null && !text(item.getProductName()).isEmpty()
                    && !"제품명없음".equals(item.getProductName())) norm.setProduct(item.getProductName().trim());
            // totalAmount is already the full line amount. Multiplying it by quantity again is incorrect.
            // Retain free/zero-value rows; never invent VAT or a missing historical amount.
            long sales = order.getTotalAmount();
            long supplyAmount = sales == 0 ? 0L : order.getSupplyPrice();
            Atom atom = new Atom(order, company, norm, sales, supplyAmount, Math.subtractExact(sales, supplyAmount), AnalyticsSiteGrouping.inspect(order,delivery),delivery,revenueRecognized(order));
            if (!req.getRecordKinds().contains(recordKind(atom))) continue;
            if (!req.getKeyword().isEmpty()) {
                String haystack = req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.COMPANY
                        ? (company == null ? "업체 정보 없음" : text(company.getCompanyName()) + " " + company.getId())
                        : String.join(" ", display(norm.getTop()), seriesLabel(norm), seriesId(norm), display(norm.getProduct()), display(norm.getColor()));
                if (!haystack.toLowerCase(Locale.ROOT).contains(req.getKeyword().toLowerCase(Locale.ROOT))) continue;
            }
            atoms.add(atom);
        }

        long normalized=System.nanoTime();
        if((normalized-started)/1_000_000>=1000)LOG.info("analytics-load dbMs={} normalizeMs={} fetchedRows={} selectedOrders={}",(readFinished-started)/1_000_000,(normalized-readFinished)/1_000_000,source.size(),atoms.size());else LOG.debug("analytics-load dbMs={} normalizeMs={} fetchedRows={} selectedOrders={}",(readFinished-started)/1_000_000,(normalized-readFinished)/1_000_000,source.size(),atoms.size());
        return atoms;
    }

    private AnalyticsQueryRequest normalize(AnalyticsQueryRequest input, boolean export) {
        if (input == null || input.getPrimaryY() == null) throw bad("업체별 또는 제품별을 먼저 선택해 주세요.");
        if (input.getFromDate() != null && input.getToDate() != null && input.getFromDate().isAfter(input.getToDate()))
            throw bad("발주 시작일은 종료일보다 늦을 수 없습니다.");
        for (LocalDate date : new LocalDate[] {input.getFromDate(), input.getToDate()})
            if (date != null && (date.getYear() < 1000 || date.getYear() > 9998)) throw bad("유효한 발주일을 입력해 주세요.");
        if (input.getPage() < 0 || !export && (input.getSize() < 1 || input.getSize() > 500))
            throw bad("조회 페이지와 페이지 크기를 확인해 주세요. 한 페이지는 1~500행입니다.");
        AnalyticsQueryRequest req = new AnalyticsQueryRequest();
        req.setFromDate(input.getFromDate()); req.setToDate(input.getToDate()); req.setPrimaryY(input.getPrimaryY());
        req.setPage(input.getPage()); req.setSize(export ? Integer.MAX_VALUE : input.getSize());
        List<String> metrics = input.getMetrics() == null || input.getMetrics().isEmpty() ? DEFAULT_METRICS : input.getMetrics();
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (String metric : metrics) {
            try { AnalyticsMetric.valueOf(metric); } catch (IllegalArgumentException | NullPointerException e) { throw bad("지원하지 않는 지표입니다."); }
            selected.add(metric);
        }
        req.setMetrics(List.copyOf(selected));
        if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.COMPANY) {
            req.setAddressFilter(input.getAddressFilter());
            if (input.getHourRanges() != null) {
                if (input.getHourRanges().size() > 24) throw bad("시간대는 최대 24개 구간까지 지정해 주세요.");
                for (var hour : input.getHourRanges())
                    if (hour == null || hour.getStartHour() < 0 || hour.getStartHour() > 23
                            || hour.getEndHour() < 0 || hour.getEndHour() > 23) throw bad("시간대는 0~23시로 입력해 주세요.");
                req.setHourRanges(List.copyOf(input.getHourRanges()));
            }
        }
        var original = input.getProductBreakdown();
        var breakdown = new AnalyticsQueryRequest.ProductBreakdown();
        if (original != null) {
            breakdown.setIncludeStandard(original.isIncludeStandard());
            breakdown.setIncludeNonStandard(original.isIncludeNonStandard());
        }
        breakdown.setStandardLevel(level(original == null ? null : original.getStandardLevel(), true));
        breakdown.setNonStandardLevel(level(original == null ? null : original.getNonStandardLevel(), false));
        if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.PRODUCT
                && !breakdown.isIncludeStandard() && !breakdown.isIncludeNonStandard())
            throw bad("규격 또는 비규격 분류를 하나 이상 선택해 주세요.");
        req.setProductBreakdown(breakdown);
        req.setKeyword(text(input.getKeyword()));
        if (req.getKeyword().length() > 100) throw bad("검색어는 100자 이하로 입력해 주세요.");
        List<String> kinds = List.of("PAID", "RETURN", "COLLECTION", "ADJUSTMENT");
        List<String> selectedKinds = input.getRecordKinds() == null ? kinds : new ArrayList<>(new LinkedHashSet<>(input.getRecordKinds()));
        if (selectedKinds.isEmpty() || selectedKinds.stream().anyMatch(kind -> kind == null || !kinds.contains(kind))) throw bad("주문 유형을 하나 이상 올바르게 선택해 주세요.");
        req.setRecordKinds(List.copyOf(selectedKinds));
        String grouping = text(input.getTimeGrouping()).toUpperCase(Locale.ROOT);
        if (grouping.isEmpty()) grouping = "NONE";
        if (!List.of("NONE", "DAY", "WEEK", "MONTH").contains(grouping)) throw bad("지원하지 않는 기간별 보기입니다.");
        req.setTimeGrouping(grouping);
        AnalyticsPeriodPolicy.validate(req.getFromDate(),req.getToDate(),grouping);
        String deliveryView = text(input.getDeliveryView()).toUpperCase(Locale.ROOT);
        if (deliveryView.isEmpty()) deliveryView="NONE";
        if (!List.of("NONE","METHOD","COMPOSITION","HANDLER").contains(deliveryView)) throw bad("배송수단 보기 방식을 확인해 주세요.");
        if (!"NONE".equals(deliveryView)) {
            if (!"NONE".equals(grouping)) throw bad("배송수단 비교와 기간 추이는 함께 사용할 수 없습니다. 보기 방식을 하나 선택해 주세요.");
            if (req.getPrimaryY()==AnalyticsQueryRequest.PrimaryY.PRODUCT && (!"CATEGORY".equals(breakdown.getStandardLevel()) || !"SORT".equals(breakdown.getNonStandardLevel())))
                throw bad("배송수단 비교는 제품 대분류 기준입니다. 시리즈·제품·색상 분류를 해제해 주세요.");
        }
        req.setDeliveryView(deliveryView);
        String deliveryMethod=text(input.getDeliveryMethod());if(deliveryMethod.isEmpty())deliveryMethod="ALL";
        if(!deliveryMethod.equals("ALL")&&!deliveryMethod.equals("UNASSIGNED")&&!deliveryMethod.matches("[1-9][0-9]{0,18}"))throw bad("배송수단 필터를 확인해 주세요.");
        req.setDeliveryMethod(deliveryMethod);
        String handler=text(input.getDeliveryHandler());if(handler.isEmpty())handler="ALL";
        if(!handler.matches("ALL|UNASSIGNED|[1-9][0-9]{0,18}"))throw bad("배송 담당자 필터를 확인해 주세요.");
        req.setDeliveryHandler(handler);
        String chartType = text(input.getChartType()).toUpperCase(Locale.ROOT);
        if (chartType.isEmpty()) chartType = "BAR";
        if (!List.of("BAR", "HORIZONTAL", "LINE").contains(chartType)) throw bad("지원하지 않는 그래프 형태입니다.");
        req.setChartType(chartType);
        List<String> chartMetrics = input.getChartMetrics() == null || input.getChartMetrics().isEmpty()
                ? List.of(req.getMetrics().get(0)) : new ArrayList<>(new LinkedHashSet<>(input.getChartMetrics()));
        if (chartMetrics.size() > AnalyticsChartPolicy.MAX_METRICS) throw bad("그래프 지표는 최대 " + AnalyticsChartPolicy.MAX_METRICS + "개까지 선택해 주세요.");
        for (String code : chartMetrics) {
            AnalyticsMetric metric;
            try { metric = AnalyticsMetric.valueOf(code); } catch (Exception e) { throw bad("그래프 지표를 확인해 주세요."); }
            if (!req.getMetrics().contains(code)) throw bad("그래프 지표는 표에 추가된 지표 중에서 선택해 주세요.");
        }
        if ("COMPOSITION".equals(deliveryView) && chartMetrics.size()!=1) throw bad("배송수단 구성 그래프는 한 지표를 배송수단별로 비교합니다. 그래프 지표를 하나 선택해 주세요.");
        req.setChartMetrics(List.copyOf(chartMetrics));
        if (input.getChartLimit() < 0 || input.getChartLimit() > 100) throw bad("그래프 표시 범위는 0~100개입니다. 0은 기간 추이의 전체 구간입니다.");
        req.setChartLimit(input.getChartLimit() == 0 && "NONE".equals(grouping) ? 10 : input.getChartLimit());
        req.setChartSortDir("asc".equalsIgnoreCase(input.getChartSortDir()) ? "asc" : "desc");
        req.setCompactTable(input.isCompactTable());
        Set<String> allowed = new LinkedHashSet<>();
        for (AnalyticsMetric metric : AnalyticsMetric.values()) allowed.add(metric.key());
        if (!"NONE".equals(req.getTimeGrouping())) allowed.add("period");
        else allowed.addAll(req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.COMPANY
                ? List.of("companyName", "ownerName", "address") : List.of("type", "label"));
        if (!"NONE".equals(deliveryView)) allowed.add("deliveryName");
        if ("HANDLER".equals(deliveryView)) { allowed.removeAll(List.of("deliveryName","companyName","ownerName","address","type","label")); allowed.add("handlerName"); }
        String sort = text(input.getSortKey());
        if (sort.isEmpty() || "rank".equals(sort)) sort = "NONE".equals(req.getTimeGrouping()) ? metricKey(req.getMetrics().get(0)) : "period";
        if ("METHOD".equals(deliveryView)) allowed.removeAll(List.of("companyName","ownerName","address","type","label"));
        if (!allowed.contains(sort)) throw bad("현재 행 기준에서 사용할 수 없는 정렬 항목입니다.");
        req.setSortKey(sort);
        req.setSortDir("period".equals(sort) && text(input.getSortKey()).isEmpty() ? "asc" : "asc".equalsIgnoreCase(input.getSortDir()) ? "asc" : "desc");
        return req;
    }

    private String level(String value, boolean standard) {
        String normalized = text(value).toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) return standard ? "CATEGORY" : "SORT";
        if (!(standard ? List.of("CATEGORY", "SERIES", "PRODUCT", "COLOR") : List.of("SORT", "SERIES", "PRODUCT", "COLOR"))
                .contains(normalized)) throw bad("지원하지 않는 제품 분류 단계입니다.");
        return normalized;
    }

    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    private String text(String value) { return value == null ? "" : value.trim(); }
    private String display(String value) { return text(value).isEmpty() ? "분류 정보 없음" : value.trim(); }
    private boolean matchesHours(LocalDateTime date, List<AnalyticsQueryRequest.HourRange> hours) {
        if (hours == null || hours.isEmpty()) return true;
        int hour = date.getHour();
        return hours.stream().anyMatch(range -> range.getStartHour() <= range.getEndHour()
                ? hour >= range.getStartHour() && hour <= range.getEndHour()
                : hour >= range.getStartHour() || hour <= range.getEndHour());
    }
    private boolean matchesAddress(CompanyInfo company, AnalyticsQueryRequest.AddressFilter filter) {
        if (filter == null) return true;
        if (company == null) return text(filter.getProvince()).isEmpty() && text(filter.getCity()).isEmpty() && text(filter.getDistrict()).isEmpty();
        return (text(filter.getProvince()).isEmpty() || KoreanAdministrativeRegionNormalizer.canonicalProvinceName(filter.getProvince())
                        .equals(KoreanAdministrativeRegionNormalizer.canonicalProvinceName(company.getDoName())))
                && (text(filter.getCity()).isEmpty() || text(filter.getCity()).equals(text(company.getSiName())))
                && (text(filter.getDistrict()).isEmpty() || text(filter.getDistrict()).equals(text(company.getGuName())));
    }
    private String address(CompanyInfo company) {
        if (company == null) return "지역 정보 없음";
        String result = List.of(text(company.getDoName()), text(company.getSiName()), text(company.getGuName())).stream()
                .filter(s -> !s.isEmpty()).collect(Collectors.joining(" "));
        return result.isEmpty() ? "지역 정보 없음" : result;
    }

    private Group companyGroup(Atom atom) {
        return new Group(new Key("COMPANY", List.of(atom.company == null ? "unknown" : String.valueOf(atom.company.getId()))),
                atom.company == null ? "업체 정보 없음" : display(atom.company.getCompanyName()));
    }
    private String companyLabel(Group group, Map<String, Long> counts) {
        return group.key.type.equals("COMPANY") && counts.getOrDefault(group.label, 0L) > 1
                ? group.label + " (업체 #" + group.key.path.get(0) + ")" : group.label;
    }
    private static final Set<String> NO_SERIES = Set.of("", "분류전체", "중분류없음", "중분류 없음", "분류없음", "분류 없음", "시리즈 없음", "-");
    private boolean missingSeries(ProductOptionNormalized norm) {
        return NO_SERIES.contains(text(norm.getMid()));
    }
    private String seriesLabel(ProductOptionNormalized norm) {
        return missingSeries(norm) ? "시리즈 미등록" : text(norm.getMid());
    }
    // Keep historical names unchanged. A real ID is an extra key component,
    // never a replacement for the order-time category or the recorded series.
    private String seriesId(ProductOptionNormalized norm) {
        Object raw=norm.getRaw()==null ? null : norm.getRaw().get("제품시리즈ID");
        if (raw==null) return "";
        String id=raw.toString().trim();
        return id.matches("[1-9][0-9]{0,18}") ? id : "";
    }
    private Group productGroup(Atom atom, String level, boolean includeType) {
        var norm = atom.norm;
        List<String> path = switch (level) {
            case "SERIES" -> List.of(display(norm.getTop()), seriesLabel(norm));
            case "PRODUCT" -> List.of(display(norm.getTop()), seriesLabel(norm), display(norm.getProduct()));
            case "COLOR" -> List.of(display(norm.getColor()));
            default -> List.of(display(norm.getTop()));
        };
        String type = atom.order.isStandard() ? "규격" : "비규격";
        String label = String.join(" / ", path);
        if ("SERIES".equals(level) || "PRODUCT".equals(level)) {
            String id=seriesId(norm);
            if (!id.isEmpty()) {
                List<String> identity=new ArrayList<>(path);
                identity.add("series-id:"+id);
                path=List.copyOf(identity);
                label += " · ID "+id;
            }
        }
        return new Group(new Key(type, path), includeType ? type + " · " + label : label);
    }
    private Map<Group, List<Atom>> groups(List<Atom> atoms, Function<Atom, Group> group) {
        Map<Group, List<Atom>> result = new LinkedHashMap<>();
        for (Atom atom : atoms) result.computeIfAbsent(group.apply(atom), ignored -> new ArrayList<>()).add(atom);
        return result;
    }
    private String recordKind(Atom atom) {
        long quantity = atom.order.getQuantity();
        if (quantity < 0) return "COLLECTION";
        if (quantity > 0 && atom.sales == 0) return "RETURN";
        if (quantity > 0 && atom.sales > 0) return "PAID";
        return "ADJUSTMENT";
    }
    private LocalDate period(LocalDate date, String grouping) {
        return switch (grouping) {
            case "WEEK" -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case "MONTH" -> date.withDayOfMonth(1);
            default -> date;
        };
    }
    private LocalDate nextPeriod(LocalDate date, String grouping) {
        return switch (grouping) { case "WEEK" -> date.plusWeeks(1); case "MONTH" -> date.plusMonths(1); default -> date.plusDays(1); };
    }
    private List<Map<String, Object>> timeRows(List<Atom> atoms, AnalyticsQueryRequest req) {
        Map<LocalDate, List<Atom>> grouped = new TreeMap<>();
        for (Atom atom : atoms) grouped.computeIfAbsent(period(atom.order.getCreatedAt().toLocalDate(), req.getTimeGrouping()), key -> new ArrayList<>()).add(atom);
        LocalDate from = req.getFromDate() == null ? (grouped.isEmpty() ? null : grouped.keySet().iterator().next()) : req.getFromDate();
        LocalDate to = req.getToDate() == null ? (grouped.isEmpty() ? null : ((TreeMap<LocalDate,List<Atom>>)grouped).lastKey()) : req.getToDate();
        if (from != null && to != null) {
            LocalDate start=period(from,req.getTimeGrouping()), end=period(to,req.getTimeGrouping());
            AnalyticsPeriodPolicy.validate(from,to,req.getTimeGrouping());
            for(LocalDate date=start;!date.isAfter(end);date=nextPeriod(date,req.getTimeGrouping())) grouped.putIfAbsent(date,List.of());
        }
        List<Map<String,Object>> rows=new ArrayList<>();
        for(var entry:grouped.entrySet()) {
            Map<String,Object> row=values(entry.getValue());
            row.put("period", "MONTH".equals(req.getTimeGrouping()) ? entry.getKey().format(DateTimeFormatter.ofPattern("yyyy-MM")) : entry.getKey().toString());
            row.put("detailScope", AnalyticsDetailsDtos.Scope.builder().mode("PERIOD").period((String)row.get("period")).build());
            rows.add(row);
        }
        return rows;
    }
    private void add(Map<String, Long> values, String key, long amount) {
        values.put(key, Math.addExact(values.get(key), amount));
    }
    private Totals totals(List<Atom> atoms) {
        Map<String, Long> values = new LinkedHashMap<>();
        for (AnalyticsMetric metric : AnalyticsMetric.values()) values.put(metric.key(), 0L);
        for (Atom atom : atoms) {
            long qty = atom.order.getQuantity(), rawAmount = atom.sales;
            boolean recognized = atom.recognized;
            long amount = recognized ? rawAmount : 0;
            add(values,"salesIncludingPending",rawAmount);add(values,"supplyIncludingPending",atom.supplyAmount);add(values,"vatIncludingPending",atom.vatAmount);
            add(values,"pendingSales",recognized?0:rawAmount);add(values,"pendingSupplyAmount",recognized?0:atom.supplyAmount);add(values,"pendingVatAmount",recognized?0:atom.vatAmount);
            add(values, "sales", amount); add(values, "supplyAmount", recognized?atom.supplyAmount:0); add(values, "vatAmount", recognized?atom.vatAmount:0);
            add(values, "taskCount", 1); add(values, "qty", qty);
            if (qty < 0) {
                add(values, "collectionOrderCount", 1); add(values, "collectionQty", -qty); add(values, "collectionSales", amount);
            } else if (qty > 0 && rawAmount == 0) {
                add(values, "returnOrderCount", 1); add(values, "returnQty", qty);
            } else if (qty > 0 && rawAmount > 0) {
                add(values, "paidOrderCount", 1); add(values, "paidQty", qty); add(values, "paidSales", amount);
            } else {
                add(values, "adjustmentOrderCount", 1); add(values, "adjustmentQty", qty); add(values, "adjustmentSales", amount);
            }
            if (qty > 0) {
                add(values, "productionRequestQty", qty);
                if (atom.order.getStatus() != null && atom.recognized)
                    add(values, "productionDoneQty", qty);
            }
        }
        values.put("taskGroupCount", atoms.stream().map(a->a.order.getTask()).filter(java.util.Objects::nonNull).map(t->t.getId()).filter(java.util.Objects::nonNull).distinct().count());
        for (Atom atom : atoms) {
            if (atom.delivery.delivery()) {
                add(values,"deliveryCount",1);
                add(values,atom.order.getStatus()==OrderStatus.DELIVERY_DONE?"deliveryDoneCount":"deliveryPendingCount",1);
            } else add(values,"nonDeliveryCount",1);
            if (atom.delivery.site()) {
                add(values,"siteOrderCount",1);
                if (!atom.site.known()) add(values,"siteUnresolvedOrderCount",1);
            } else if (atom.delivery.handled()) add(values,"directDeliveryCount",1);
        }
        values.put("siteDeliveryCount",atoms.stream().map(a->a.site.key()).filter(java.util.Objects::nonNull).distinct().count());
        values.put("productionPendingQty", values.get("productionRequestQty") - values.get("productionDoneQty"));
        return new Totals(values.get("sales"), values.get("taskCount"), values.get("qty"), values);
    }
    private List<Map<String, Object>> companyRows(List<Atom> atoms, AnalyticsQueryRequest req) {
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<Group, List<Atom>> grouped = groups(atoms, this::companyGroup);
        Map<String, Long> labels = grouped.keySet().stream().collect(Collectors.groupingBy(Group::label, Collectors.counting()));
        for (var entry : grouped.entrySet()) {
            Map<String, Object> row = values(entry.getValue());
            row.put("companyName", companyLabel(entry.getKey(), labels));
            row.put("companyId", entry.getValue().get(0).company == null ? null : entry.getValue().get(0).company.getId());
            row.put("detailScope", AnalyticsDetailsDtos.Scope.builder().mode("COMPANY").companyId((Long)row.get("companyId")).build());
            String owners = entry.getValue().stream().map(a -> a.order.getTask() == null || a.order.getTask().getRequestedBy() == null
                    ? "" : text(a.order.getTask().getRequestedBy().getName())).filter(s -> !s.isEmpty()).distinct().sorted()
                    .collect(Collectors.joining(", "));
            row.put("ownerName", owners.isEmpty() ? "-" : owners);
            if (req.getAddressFilter() != null) row.put("address", address(entry.getValue().get(0).company));
            rows.add(row);
        }
        return rows;
    }
    private List<Map<String, Object>> productRows(List<Atom> atoms, AnalyticsQueryRequest req) {
        var breakdown = req.getProductBreakdown();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (var entry : groups(atoms, a -> productGroup(a, a.order.isStandard() ? breakdown.getStandardLevel() : breakdown.getNonStandardLevel(), false)).entrySet()) {
            Map<String, Object> row = values(entry.getValue());
            row.put("type", entry.getKey().key.type); row.put("label", entry.getKey().label);
            row.put("detailScope", AnalyticsDetailsDtos.Scope.builder().mode("PRODUCT").standard("규격".equals(entry.getKey().key.type)).path(entry.getKey().key.path).build());
            rows.add(row);
        }
        return rows;
    }
    private Map<String, Object> values(List<Atom> atoms) {
        Totals total = totals(atoms);
        Map<String, Object> row = new LinkedHashMap<>();
        total.values.forEach(row::put);
        return row;
    }
    private long number(Object value) { return value instanceof Number n ? n.longValue() : 0; }
    private void sortRows(List<Map<String, Object>> rows, AnalyticsQueryRequest req) {
        String key = req.getSortKey();
        Comparator<Map<String, Object>> comparator = AnalyticsMetric.forKey(key) != null
                ? Comparator.comparingLong(row -> number(row.get(key)))
                : Comparator.comparing(row -> String.valueOf(row.getOrDefault(key, "")), String.CASE_INSENSITIVE_ORDER);
        if ("desc".equals(req.getSortDir())) comparator = comparator.reversed();
        comparator = comparator.thenComparing(row -> String.valueOf(row.getOrDefault("handlerName", "")))
                .thenComparing(row -> String.valueOf(row.getOrDefault("companyName", row.getOrDefault("type", ""))))
                .thenComparing(row -> String.valueOf(row.getOrDefault("label", row.getOrDefault("companyId", ""))));
        rows.sort(comparator);
    }
    private List<AnalyticsQueryResponse.ColumnMeta> columns(AnalyticsQueryRequest req) {
        List<AnalyticsQueryResponse.ColumnMeta> result = new ArrayList<>();
        result.add(column("rank", "순위", "현재 표 정렬 기준 순위입니다."));
        if (!"NONE".equals(req.getTimeGrouping())) {
            result.add(column("period", switch(req.getTimeGrouping()){case "WEEK"->"주 시작일";case "MONTH"->"월";default->"발주일";},
                    "선택한 업체/제품 대상의 기간별 합계입니다. 주별은 월요일 시작이며 입력한 발주일 범위 안의 데이터만 포함합니다."));
        } else if ("HANDLER".equals(req.getDeliveryView())) {
            result.add(column("handlerName", "배송 담당자", "직배송·현장배송의 현재 배정 담당자입니다. 같은 이름도 ID로 구분하고 미지정도 포함합니다. 재배정 시 조회 결과가 바뀝니다."));
        } else if ("METHOD".equals(req.getDeliveryView())) {
            result.add(column("deliveryName", "배송수단", "실제 품목의 배송수단 ID로 구분하며 미지정도 포함합니다."));
        } else if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.COMPANY) {
            result.add(column("companyName", "업체명", "이름이 같아도 서로 다른 업체 ID는 합치지 않습니다."));
            result.add(column("ownerName", "요청자", "조회된 주문의 업체 소속 요청자입니다. 여러 명이면 함께 표시합니다."));
            if (req.getAddressFilter() != null) result.add(column("address", "지역(도/시/구)", "업체의 등록 주소 기준입니다."));
        } else {
            result.add(column("type", "구분", "규격과 비규격을 구별합니다."));
            result.add(column("label", "제품 기준", "선택한 분류 단계로 집계합니다. 같은 시리즈·제품명도 상위 분류가 다르면 구별합니다."));
        }
        if ("COMPOSITION".equals(req.getDeliveryView())) result.add(column("deliveryName", "배송수단", "각 업체 또는 제품 대분류 안의 배송수단 구성입니다."));
        for (String code : req.getMetrics()) {
            AnalyticsMetric metric = AnalyticsMetric.valueOf(code);
            result.add(AnalyticsQueryResponse.ColumnMeta.builder().key(metric.key()).label(metric.label())
                    .unit(metric.unit()).help(metric.help()).build());
        }
        return result;
    }
    private AnalyticsQueryResponse.ColumnMeta column(String key, String label, String help) {
        return AnalyticsQueryResponse.ColumnMeta.builder().key(key).label(label).help(help).build();
    }
    private String metricKey(String code) { return AnalyticsMetric.valueOf(code).key(); }
    private String metricLabel(String code) { return AnalyticsMetric.valueOf(code).label(); }
    private String sortLabel(String key) {
        AnalyticsMetric metric = AnalyticsMetric.forKey(key);
        if (metric != null) return metric.label();
        return switch (key) { case "handlerName" -> "배송 담당자"; case "deliveryName" -> "배송수단"; case "companyName" -> "업체명"; case "ownerName" -> "요청자"; case "address" -> "지역"; case "type" -> "구분"; case "period" -> "기간"; default -> "제품 기준"; };
    }
    private String levelLabel(String level) { return switch (level) {
        case "SERIES" -> "시리즈"; case "PRODUCT" -> "제품"; case "COLOR" -> "색상"; default -> "대분류";
    }; }
    private AnalyticsQueryResponse.Meta meta(AnalyticsQueryRequest req) {
        var filter = req.getAddressFilter();
        String addressText = filter == null ? "전체" : List.of(text(filter.getProvince()), text(filter.getCity()), text(filter.getDistrict()))
                .stream().filter(s -> !s.isEmpty()).collect(Collectors.joining(" "));
        String hour = req.getHourRanges() == null || req.getHourRanges().isEmpty() ? "전체" : req.getHourRanges().stream()
                .map(r -> r.getStartHour() + "~" + r.getEndHour() + "시").collect(Collectors.joining(", "));
        String dimensions = "제품 분류: 없음";
        if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.PRODUCT) {
            var b = req.getProductBreakdown(); List<String> parts = new ArrayList<>();
            if (b.isIncludeStandard()) parts.add("규격(" + levelLabel(b.getStandardLevel()) + ")");
            if (b.isIncludeNonStandard()) parts.add("비규격(" + levelLabel(b.getNonStandardLevel()) + ")");
            dimensions = "제품 분류: " + String.join(", ", parts);
        }
        return AnalyticsQueryResponse.Meta.builder()
                .periodText("발주일: " + (req.getFromDate() == null ? "과거 전체" : req.getFromDate()) + " ~ "
                        + (req.getToDate() == null ? "미래 전체" : req.getToDate()))
                .yAxisText("행 기준: " + (!"NONE".equals(req.getTimeGrouping())?"발주 기간":"HANDLER".equals(req.getDeliveryView()) ? "배송 담당자별" : "METHOD".equals(req.getDeliveryView()) ? "배송수단별" : req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.COMPANY ? "업체별" : "제품별"))
                .ySubText("보조 조건: " + (filter == null && "전체".equals(hour) ? "없음" : (filter != null ? "주소 " : "") + (!"전체".equals(hour) ? "시간대" : "")))
                .xAxisText("선택 지표: " + req.getMetrics().stream().map(this::metricLabel).collect(Collectors.joining(", ")))
                .xDimText(dimensions).addressText("주소: " + (addressText.isEmpty() ? "전체" : addressText)).hourText("시간대: " + hour)
                .sortText("표 정렬: " + sortLabel(req.getSortKey()) + ("asc".equals(req.getSortDir()) ? " 오름차순" : " 내림차순"))
                .viewText("보기: " + (!"NONE".equals(req.getDeliveryView()) ? ("HANDLER".equals(req.getDeliveryView())?"배송 담당자별 · 직배송/현장배송":"METHOD".equals(req.getDeliveryView())?"배송수단별 합계":"업체/제품별 배송수단 구성") : switch(req.getTimeGrouping()){case "DAY"->"일별 추이";case "WEEK"->"주별 추이";case "MONTH"->"월별 추이";default->"업체/제품 비교";}))
                .filterText("배송수단 필터: " + deliveryFilterText(req.getDeliveryMethod()) + " / 배송 담당자: " + ("ALL".equals(req.getDeliveryHandler())?"전체": "UNASSIGNED".equals(req.getDeliveryHandler())?"미지정":"#"+req.getDeliveryHandler()) + " / 검색: " + (req.getKeyword().isEmpty()?"전체":req.getKeyword()) + " / 유형: " + req.getRecordKinds().stream().map(kind->switch(kind){case "PAID"->"유상 주문";case "RETURN"->"0원 반품용";case "COLLECTION"->"회수";default->"기타 조정";}).collect(Collectors.joining(", ")))
                .generatedAtText("조회시각: " + ZonedDateTime.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + " KST")
                .compactTable(req.isCompactTable())
                .basisText(BASIS + " / 현장건수: 현장배송의 현재 출고일·실제 배송지·수단 ID·담당자 ID가 같은 주문을 중복 제거. 정보 부족 주문 별도. 조회/추이는 발주일이며 현장 묶음은 출고일. 주소필터·지역요약은 업체 등록주소 기준. 생산 완료는 현재 상태 기준이며 완료일 실적 아님.").chartBasisText("그래프: " + req.getChartMetrics().stream().map(this::metricLabel).collect(Collectors.joining(" / ")) + " · " + ("NONE".equals(req.getTimeGrouping()) ? ("asc".equals(req.getChartSortDir())?"작은 값부터":"큰 값부터") : "시간순") + " / 5개 요약은 첫 그래프 지표의 " + ("NONE".equals(req.getTimeGrouping())&&"asc".equals(req.getChartSortDir())?"작은 값부터":"큰 값부터"))
                .build();
    }
    private AnalyticsQueryResponse.Summary summary(List<Atom> atoms, AnalyticsQueryRequest req) {
        LinkedHashSet<String> codes=new LinkedHashSet<>(req.getChartMetrics());codes.addAll(req.getMetrics());
        List<AnalyticsQueryResponse.ColumnMeta> summaryColumns=codes.stream().map(code->{var metric=AnalyticsMetric.valueOf(code);return AnalyticsQueryResponse.ColumnMeta.builder().key(metric.key()).label(metric.label()).unit(metric.unit()).help(metric.help()).build();}).toList();
        boolean ascending="NONE".equals(req.getTimeGrouping())&&"asc".equals(req.getChartSortDir());
        var builder = AnalyticsQueryResponse.Summary.builder().title(ascending?"하위 5개 요약":"상위 5개 요약").metricColumns(summaryColumns);
        if (req.getPrimaryY() == AnalyticsQueryRequest.PrimaryY.COMPANY) {
            return builder.topCompanies(top(atoms, this::companyGroup, req))
                    .topRegions(top(atoms, a -> new Group(new Key("REGION", List.of(address(a.company))), address(a.company)), req)).build();
        }
        return builder.topCategories(top(atoms, a -> productGroup(a, "CATEGORY", true), req))
                .topSeries(top(atoms, a -> productGroup(a, "SERIES", true), req))
                .topProducts(top(atoms, a -> productGroup(a, "PRODUCT", true), req)).build();
    }
    private List<AnalyticsQueryResponse.RankItem> top(List<Atom> atoms, Function<Atom, Group> group, AnalyticsQueryRequest req) {
        List<AnalyticsQueryResponse.RankItem> result = new ArrayList<>();
        Map<Group, List<Atom>> grouped = groups(atoms, group);
        Map<String, Long> labels = grouped.keySet().stream().collect(Collectors.groupingBy(Group::label, Collectors.counting()));
        for (var entry : grouped.entrySet()) {
            Totals total = totals(entry.getValue());
            result.add(AnalyticsQueryResponse.RankItem.builder().name(companyLabel(entry.getKey(), labels))
                    .sales(total.sales).taskCount(total.count).qty(total.qty).metrics(total.values).build());
        }
        String metric = metricKey(req.getChartMetrics().get(0));
        Comparator<AnalyticsQueryResponse.RankItem> rankOrder=Comparator.comparingLong(item->item.getMetrics().get(metric));
        if(!("NONE".equals(req.getTimeGrouping())&&"asc".equals(req.getChartSortDir())))rankOrder=rankOrder.reversed();
        result.sort(rankOrder.thenComparing(AnalyticsQueryResponse.RankItem::getName));
        List<AnalyticsQueryResponse.RankItem> limited = new ArrayList<>(result.subList(0, Math.min(5, result.size())));
        for (int i = 0; i < limited.size(); i++) limited.get(i).setRank(i + 1);
        return limited;
    }
    private AnalyticsQueryResponse.ChartData chart(List<Map<String, Object>> rows, AnalyticsQueryRequest req, List<Atom> atoms, boolean print) {
        if(rows.isEmpty()) return null;
        if ("COMPOSITION".equals(req.getDeliveryView())) return deliveryChart(rows,req,atoms,print);
        String key=metricKey(req.getChartMetrics().get(0)); boolean trend=!"NONE".equals(req.getTimeGrouping());
        Comparator<Map<String,Object>> order=trend?Comparator.comparing(row->String.valueOf(row.get("period"))):Comparator.comparingLong(row->number(row.get(key)));
        if(!trend&&"desc".equals(req.getChartSortDir()))order=order.reversed();
        if(!trend)order=order.thenComparing(row->String.valueOf(row.getOrDefault("companyName",row.getOrDefault("label",""))));
        List<Map<String,Object>> sorted=rows.stream().sorted(order).toList();
        int limit=req.getChartLimit()==0?5000:req.getChartLimit(), start=trend?Math.max(0,sorted.size()-limit):0, end=Math.min(sorted.size(),start+limit);
        List<Map<String,Object>> selected=sorted.subList(start,end);
        List<String> labels=selected.stream().map(row->trend?String.valueOf(row.get("period")):"HANDLER".equals(req.getDeliveryView())?String.valueOf(row.get("handlerName")):"METHOD".equals(req.getDeliveryView())?String.valueOf(row.get("deliveryName")):req.getPrimaryY()==AnalyticsQueryRequest.PrimaryY.COMPANY?String.valueOf(row.get("companyName")):row.get("type")+" · "+row.get("label")).toList();
        List<AnalyticsQueryResponse.ChartSeries> series=new ArrayList<>();
        for(int i=0;i<req.getChartMetrics().size();i++) {
            AnalyticsMetric metric=AnalyticsMetric.valueOf(req.getChartMetrics().get(i));
            series.add(AnalyticsQueryResponse.ChartSeries.builder().key(metric.key()).label(metric.label()).unit(metric.unit()).color(AnalyticsChartPolicy.color(i))
                    .values(selected.stream().map(row->(Number)row.get(metric.key())).toList()).build());
        }
        double max=series.stream().flatMap(s->s.getValues().stream()).mapToDouble(v->Math.abs(v.doubleValue())).max().orElse(0);
        String title=(series.size()>4 ? series.get(0).getLabel()+" 외 "+(series.size()-1)+"개 지표" : series.stream().map(AnalyticsQueryResponse.ChartSeries::getLabel).collect(Collectors.joining(" / ")))
                +(trend?" · 기간 추이":" · "+("asc".equals(req.getChartSortDir())?"작은 값":"큰 값")+"부터 "+selected.size()+"개");
        var chart=AnalyticsQueryResponse.ChartData.builder().title(title).type(req.getChartType().toLowerCase(Locale.ROOT))
                .labels(labels).values(series.get(0).getValues()).series(series).unit(series.stream().map(AnalyticsQueryResponse.ChartSeries::getUnit).distinct().collect(Collectors.joining(" / ")))
                .valueKey(key).maxValue(max).totalPoints(rows.size())
                .note(trend&&selected.size()<rows.size()?"전체 "+rows.size()+"구간 중 최근 "+selected.size()+"구간 표시":"그래프 "+selected.size()+"개 / 표 전체 "+rows.size()+"행")
                .build();
        if(print){var pages=AnalyticsChartRenderer.pages(chart);chart.setSvgPages(pages);chart.setSvg(pages.isEmpty()?null:pages.get(0));}
        return chart;
    }
    private List<Atom> detailAtoms(AnalyticsDetailsDtos.Request input) {
        if(input==null||input.getScope()==null)throw bad("상세 조회할 행을 선택해 주세요.");
        if(input.getPage()<0||input.getSize()<1||input.getSize()>200)throw bad("상세 목록의 페이지와 크기를 확인해 주세요.");
        if(input.getSitePage()<0||input.getSiteSize()<1||input.getSiteSize()>50)throw bad("현장 목록의 페이지와 크기를 확인해 주세요. 한 페이지는 1~50개 현장입니다.");
        AnalyticsQueryRequest req=normalize(input.getQuery(),false);
        var scope=input.getScope();String mode=text(scope.getMode());
        if(!List.of("ALL","COMPANY","PRODUCT","PERIOD","HANDLER").contains(mode))throw bad("상세 조회 범위를 확인해 주세요.");
        if("COMPANY".equals(mode)&&(req.getPrimaryY()!=AnalyticsQueryRequest.PrimaryY.COMPANY||!"NONE".equals(req.getTimeGrouping())||scope.getCompanyId()!=null&&scope.getCompanyId()<1))throw bad("업체 상세 범위를 확인해 주세요.");
        if("PRODUCT".equals(mode)&&(req.getPrimaryY()!=AnalyticsQueryRequest.PrimaryY.PRODUCT||!"NONE".equals(req.getTimeGrouping())||scope.getStandard()==null||scope.getPath()==null||scope.getPath().isEmpty()||scope.getPath().size()>4||scope.getPath().stream().anyMatch(v->v==null||v.length()>255)))throw bad("제품 상세 범위를 확인해 주세요.");
        if("PERIOD".equals(mode)&&("NONE".equals(req.getTimeGrouping())||scope.getPeriod()==null||!scope.getPeriod().matches("[0-9]{4}-[0-9]{2}(-[0-9]{2})?")))throw bad("기간 상세 범위를 확인해 주세요.");
        if ("HANDLER".equals(mode) && (!"HANDLER".equals(req.getDeliveryView()) || scope.getDeliveryHandler()==null)) throw bad("배송 담당자 상세 범위를 확인해 주세요.");
        String kind=text(input.getKind());if(kind.isEmpty())kind="ALL";
        if(!List.of("ALL","DELIVERY","DELIVERY_DONE","DELIVERY_PENDING","NON_DELIVERY","DIRECT_DELIVERY","SITE_DELIVERY","SITE_UNRESOLVED","PAID","RETURN","COLLECTION","ADJUSTMENT","PRODUCTION_REQUEST","PRODUCTION_DONE","PRODUCTION_PENDING","REVENUE_RECOGNIZED","REVENUE_PENDING","PAID_RECOGNIZED","COLLECTION_RECOGNIZED","ADJUSTMENT_RECOGNIZED").contains(kind))throw bad("상세 조회 유형을 확인해 주세요.");
        String keyword=text(input.getKeyword()).toLowerCase(Locale.ROOT);if(keyword.length()>100)throw bad("상세 검색어는 100자 이하입니다.");
        String selectedDay=text(input.getDay());if(!selectedDay.isEmpty())try{LocalDate.parse(selectedDay);}catch(Exception e){throw bad("상세 조회 날짜를 확인해 주세요.");}
        String sort=text(input.getSortKey());if(!List.of("date","company","product","quantity","supplyAmount","vatAmount","amount").contains(sort))throw bad("상세 목록 정렬을 확인해 주세요.");
        List<Atom> matching=new ArrayList<>();
        if(scope.getDeliveryMethod()!=null && !scope.getDeliveryMethod().matches("UNASSIGNED|[1-9][0-9]{0,18}"))throw bad("상세 배송수단을 확인해 주세요.");
        if(scope.getDeliveryHandler()!=null && !scope.getDeliveryHandler().matches("UNASSIGNED|[1-9][0-9]{0,18}"))throw bad("상세 배송 담당자를 확인해 주세요.");
        if(scope.getSiteKey()!=null&&!scope.getSiteKey().matches("[a-f0-9]{64}"))throw bad("선택한 현장 정보를 확인해 주세요. 현장 목록에서 다시 선택해 주세요.");
        for(Atom atom:loadAtoms(req,scope)) {
            if(scope.getSiteKey()!=null&&!scope.getSiteKey().equals(atom.site.token()))continue;
            if(scope.getDeliveryHandler()!=null && (!atom.delivery.handled() || !scope.getDeliveryHandler().equals(AnalyticsDeliveryPolicy.handlerKey(atom.order))))continue;
            if(scope.getDeliveryMethod()!=null&&!scope.getDeliveryMethod().equals(deliveryKey(atom.order)))continue;
            if("COMPANY".equals(mode)&&!java.util.Objects.equals(scope.getCompanyId(),atom.company==null?null:atom.company.getId()))continue;
            if("PRODUCT".equals(mode)) {
                var b=req.getProductBreakdown();var group=productGroup(atom,atom.order.isStandard()?b.getStandardLevel():b.getNonStandardLevel(),false);
                if(scope.getStandard()!=atom.order.isStandard()||!scope.getPath().equals(group.key.path))continue;
            }
            if("PERIOD".equals(mode)&&!periodLabel(atom.order.getCreatedAt().toLocalDate(),req.getTimeGrouping()).equals(scope.getPeriod()))continue;
            boolean positive=atom.order.getQuantity()>0, done=positive&&atom.order.getStatus()!=null&&atom.recognized;
            if(!switch(kind){case "ALL"->true;case "DELIVERY"->atom.delivery.delivery();case "DELIVERY_DONE"->atom.delivery.delivery()&&atom.order.getStatus()==OrderStatus.DELIVERY_DONE;case "DELIVERY_PENDING"->atom.delivery.delivery()&&atom.order.getStatus()!=OrderStatus.DELIVERY_DONE;case "NON_DELIVERY"->!atom.delivery.delivery();case "DIRECT_DELIVERY"->atom.delivery.handled()&&!atom.delivery.site();case "SITE_DELIVERY"->atom.delivery.site();case "SITE_UNRESOLVED"->atom.delivery.site()&&!atom.site.known();case "PRODUCTION_REQUEST"->positive;case "PRODUCTION_DONE"->done;case "PRODUCTION_PENDING"->positive&&!done;case "REVENUE_RECOGNIZED"->atom.recognized;case "REVENUE_PENDING"->!atom.recognized;case "PAID_RECOGNIZED"->atom.recognized&&recordKind(atom).equals("PAID");case "COLLECTION_RECOGNIZED"->atom.recognized&&recordKind(atom).equals("COLLECTION");case "ADJUSTMENT_RECOGNIZED"->atom.recognized&&recordKind(atom).equals("ADJUSTMENT");default->recordKind(atom).equals(kind);})continue;
            if(!keyword.isEmpty()) {
                String shippingDate=atom.order.getPreferredDeliveryDate()==null?"":atom.order.getPreferredDeliveryDate().toLocalDate().toString();
                String shippingAddress=atom.delivery.site()?atom.site.address():AnalyticsSiteGrouping.actualAddress(atom.order).display();
                String haystack=(atom.order.getCreatedAt().toLocalDate()+" "+shippingDate+" "+shippingAddress+" "+(atom.delivery.handled()?AnalyticsDeliveryPolicy.handlerName(atom.order):"")+" #"+atom.order.getId()+" "+(atom.company==null?"업체 정보 없음":text(atom.company.getCompanyName()))+" "+display(atom.norm.getTop())+" "+seriesLabel(atom.norm)+" "+display(atom.norm.getProduct())).toLowerCase(Locale.ROOT);
                if(!haystack.contains(keyword))continue;
            }
            matching.add(atom);
        }
        return matching;
    }
    public AnalyticsDetailsDtos.Response details(AnalyticsDetailsDtos.Request input) {
        List<Atom> matching=detailAtoms(input);
        String selectedDay=text(input.getDay()),sort=text(input.getSortKey());
        Map<String,Long> dayCounts=matching.stream().collect(Collectors.groupingBy(a->a.order.getCreatedAt().toLocalDate().toString(),TreeMap::new,Collectors.counting()));
        List<AnalyticsDetailsDtos.Day> days=dayCounts.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByKey().reversed()).map(e->AnalyticsDetailsDtos.Day.builder().date(e.getKey()).count(e.getValue()).build()).toList();
        if(!selectedDay.isEmpty())matching=matching.stream().filter(a->a.order.getCreatedAt().toLocalDate().toString().equals(selectedDay)).collect(Collectors.toCollection(ArrayList::new));
        Comparator<Atom> comparator=switch(sort){case "quantity"->Comparator.comparingInt(a->a.order.getQuantity());case "amount"->Comparator.comparingLong(a->a.sales);case "supplyAmount"->Comparator.comparingLong(a->a.supplyAmount);case "vatAmount"->Comparator.comparingLong(a->a.vatAmount);case "company"->Comparator.comparing(a->a.company==null?"":text(a.company.getCompanyName()));case "product"->Comparator.comparing(a->display(a.norm.getProduct()));default->Comparator.comparing(a->a.order.getCreatedAt());};
        if(!"asc".equalsIgnoreCase(input.getSortDir()))comparator=comparator.reversed();
        matching.sort(comparator.thenComparing(a->a.order.getId()));
        Totals total=totals(matching);int start=(int)Math.min((long)input.getPage()*input.getSize(),matching.size()),end=Math.min(start+input.getSize(),matching.size());
        List<AnalyticsDetailsDtos.Row> rows=matching.subList(start,end).stream().map(a->AnalyticsDetailsDtos.Row.builder().orderId(a.order.getId()).taskId(a.order.getTask()==null?null:a.order.getTask().getId()).deliveryHandler(a.delivery.handled()?AnalyticsDeliveryPolicy.handlerName(a.order):"—").deliveryDate(a.order.getPreferredDeliveryDate()==null?"미지정":a.order.getPreferredDeliveryDate().toLocalDate().toString()).deliveryAddress(a.delivery.site()?a.site.address():AnalyticsSiteGrouping.actualAddress(a.order).display()).siteIssue(a.site.issue()).date(a.order.getCreatedAt().toLocalDate().toString()).dateTime(a.order.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
                .companyId(a.company==null?null:a.company.getId()).companyName(a.company==null?"업체 정보 없음":display(a.company.getCompanyName())).type(a.order.isStandard()?"규격":"비규격").category(display(a.norm.getTop())).series(seriesLabel(a.norm)).product(display(a.norm.getProduct())).color(text(a.norm.getColor())).size(a.norm.getRaw().get("사이즈") instanceof String value?value:"")
                .kind(switch(recordKind(a)){case "PAID"->"유상 주문";case "RETURN"->"0원 반품용";case "COLLECTION"->"회수";default->"기타 조정";}).kindCode(recordKind(a)).quantity(a.order.getQuantity()).supplyAmount(a.supplyAmount).vatAmount(a.vatAmount).amount(a.sales).recognizedAmount(a.recognized?a.sales:0).pendingAmount(a.recognized?0:a.sales).deliveryMethod(deliveryName(a.order)).status(a.order.getStatus()==null?"상태 미등록":a.order.getStatus().getLabel()).build()).toList();
        return AnalyticsDetailsDtos.Response.builder().methods(methodSummaries(matching)).sites(sitePage(matching,input.getSitePage(),input.getSiteSize())).handlers(handlerSummaries(matching)).rows(rows).days(days).totals(total.values).totalRows(matching.size()).page(input.getPage()).size(input.getSize()).build();
    }
    public PeriodExploreDtos.Result explore(PeriodExploreDtos.Sales input) {
        if(input==null||input.source()==null||input.source().getQuery()==null)throw bad("상세 분석할 조회 조건이 필요합니다.");
        if(input.category()!=null&&(input.category().length()>255||input.standard()==null))throw bad("대분류와 규격 구분을 확인해 주세요.");
        var req=normalize(input.source().getQuery(),false);
        List<Atom> matching=detailAtoms(input.source()).stream().filter(a->input.standard()==null||input.standard()==a.order.isStandard())
            .filter(a->input.category()==null||input.category().equals(display(a.norm.getTop())))
            .filter(a->text(input.source().getDay()).isEmpty()||a.order.getCreatedAt().toLocalDate().toString().equals(text(input.source().getDay()))).toList();
        var grouped=groups(matching,a->productGroup(a,input.category()==null?"CATEGORY":"SERIES",true));
        var rows=grouped.entrySet().stream().map(e->{var a=e.getValue().get(0);return new PeriodExploreDtos.Row(e.getKey().label,display(a.norm.getTop()),a.order.isStandard(),totals(e.getValue()).values);})
            .sorted(Comparator.comparing(PeriodExploreDtos.Row::label)).toList();
        if(rows.size()>10000)throw bad("비교 대상이 너무 많습니다. 조회 기간을 줄여 주세요.");
        var metrics=req.getMetrics().stream().map(code->{var m=AnalyticsMetric.valueOf(code);return new PeriodExploreDtos.Metric(m.key(),m.label(),m.unit());}).toList();
        return new PeriodExploreDtos.Result(input.category()==null?"대분류별 비교":input.category()+" · 시리즈별 비교",metrics,rows,totals(matching).values);
    }
    private String periodLabel(LocalDate date,String grouping) { LocalDate start=period(date,grouping);return "MONTH".equals(grouping)?start.format(DateTimeFormatter.ofPattern("yyyy-MM")):start.toString(); }

    private boolean revenueRecognized(Order order) {
        return order.getStatus()!=null && Set.of(OrderStatus.PRODUCTION_DONE,OrderStatus.DISPATCH_DONE,OrderStatus.DELIVERY_DONE).contains(order.getStatus());
    }
    private String deliveryFilterText(String key) {
        if("ALL".equals(key))return "전체";if("UNASSIGNED".equals(key))return "배송수단 미지정";
        return deliveryOptions().stream().filter(d->key.equals(d.get("value"))).map(d->d.get("label")).findFirst().orElse("배송수단 #"+key);
    }
    private String deliveryKey(Order order) { return order.getDeliveryMethod()==null||order.getDeliveryMethod().getId()==null ? "UNASSIGNED" : String.valueOf(order.getDeliveryMethod().getId()); }
    private String deliveryName(Order order) { return order.getDeliveryMethod()==null ? "배송수단 미지정" : display(order.getDeliveryMethod().getMethodName())+" (#"+order.getDeliveryMethod().getId()+")"; }
    public List<Map<String,String>> deliveryOptions() {
        return analyticsOrderRepository.deliveryOptions().stream().map(d->Map.of("value",String.valueOf(d.getId()),"label",d.getMethodName()+" (#"+d.getId()+")","handled",String.valueOf(com.dev.HiddenBATHAuto.service.order.DeliveryMethodAssignmentPolicy.isDirectOrSite(d)))).toList();
    }
    public List<Map<String,String>> deliveryHandlerOptions() {
        Map<Long,String> result=new LinkedHashMap<>();
        for(var h:analyticsOrderRepository.deliveryHandlerOptions()) if(com.dev.HiddenBATHAuto.service.order.DeliveryMethodAssignmentPolicy.classify(h.getMethodName())==com.dev.HiddenBATHAuto.service.order.DeliveryMethodAssignmentPolicy.MethodGroup.DIRECT_OR_SITE)
            result.putIfAbsent(h.getId(),(text(h.getName()).isEmpty()?"이름 미등록":text(h.getName()))+" (#"+h.getId()+")");
        return result.entrySet().stream().map(e->Map.of("value",e.getKey().toString(),"label",e.getValue())).toList();
    }
    private List<AnalyticsDetailsDtos.MethodSummary> methodSummaries(List<Atom> atoms) {
        return atoms.stream().collect(Collectors.groupingBy(a->deliveryKey(a.order),LinkedHashMap::new,Collectors.toList())).entrySet().stream()
            .map(e->AnalyticsDetailsDtos.MethodSummary.builder().key(e.getKey()).name(deliveryName(e.getValue().get(0).order)).site(AnalyticsDeliveryPolicy.site(e.getValue().get(0).order)).metrics(totals(e.getValue()).values).build())
            .sorted(Comparator.comparing(AnalyticsDetailsDtos.MethodSummary::getName)).toList();
    }
    private AnalyticsDetailsDtos.SitePage sitePage(List<Atom> atoms,int page,int size) {
        List<AnalyticsDetailsDtos.SiteSummary> groups=atoms.stream().filter(a->a.site.known()).collect(Collectors.groupingBy(a->a.site.key(),LinkedHashMap::new,Collectors.toList())).values().stream().map(group->{
            var first=group.get(0);String companies=group.stream().map(a->a.company==null?"업체 정보 없음":display(a.company.getCompanyName())+" (#"+a.company.getId()+")").distinct().sorted().collect(Collectors.joining(", "));
            return AnalyticsDetailsDtos.SiteSummary.builder().key(first.site.token()).date(first.site.date()).address(first.site.address()).method(deliveryName(first.order)).handler(AnalyticsDeliveryPolicy.handlerName(first.order)).companies(companies)
                .orderCount(group.size()).quantity(group.stream().mapToLong(a->a.order.getQuantity()).sum()).completedOrderCount(group.stream().filter(a->a.order.getStatus()==OrderStatus.DELIVERY_DONE).count()).build();
        }).sorted(Comparator.comparing(AnalyticsDetailsDtos.SiteSummary::getDate).reversed().thenComparing(AnalyticsDetailsDtos.SiteSummary::getAddress).thenComparing(AnalyticsDetailsDtos.SiteSummary::getKey)).toList();
        int start=(int)Math.min((long)page*size,groups.size()),end=Math.min(start+size,groups.size());
        return AnalyticsDetailsDtos.SitePage.builder().rows(new ArrayList<>(groups.subList(start,end))).totalRows(groups.size()).unresolvedOrderCount(atoms.stream().filter(a->a.delivery.site()&&!a.site.known()).count()).page(page).size(size).build();
    }
    private List<AnalyticsDetailsDtos.HandlerSummary> handlerSummaries(List<Atom> atoms) {
        return atoms.stream().filter(a->a.delivery.handled()).collect(Collectors.groupingBy(a->AnalyticsDeliveryPolicy.handlerKey(a.order),LinkedHashMap::new,Collectors.toList())).entrySet().stream()
            .map(e->AnalyticsDetailsDtos.HandlerSummary.builder().key(e.getKey()).name(AnalyticsDeliveryPolicy.handlerName(e.getValue().get(0).order)).metrics(totals(e.getValue()).values).build())
            .sorted(Comparator.comparingLong((AnalyticsDetailsDtos.HandlerSummary h)->h.getMetrics().get("deliveryCount")).reversed().thenComparing(AnalyticsDetailsDtos.HandlerSummary::getKey)).toList();
    }
    private List<Map<String,Object>> handlerRows(List<Atom> atoms) {
        List<Map<String,Object>> rows=new ArrayList<>();
        for(var entry:atoms.stream().collect(Collectors.groupingBy(a->AnalyticsDeliveryPolicy.handlerKey(a.order),LinkedHashMap::new,Collectors.toList())).entrySet()) {
            var row=values(entry.getValue());row.put("handlerName",AnalyticsDeliveryPolicy.handlerName(entry.getValue().get(0).order));
            row.put("detailScope",AnalyticsDetailsDtos.Scope.builder().mode("HANDLER").deliveryHandler(entry.getKey()).build());rows.add(row);
        }
        return rows;
    }
    private List<Map<String,Object>> deliveryRows(List<Atom> atoms,AnalyticsQueryRequest req) {
        if("HANDLER".equals(req.getDeliveryView()))return handlerRows(atoms);
        Map<String,List<Atom>> byDelivery=atoms.stream().collect(Collectors.groupingBy(a->deliveryKey(a.order),LinkedHashMap::new,Collectors.toList()));
        List<Map<String,Object>> result=new ArrayList<>();
        for(var entry:byDelivery.entrySet()) {
            List<Map<String,Object>> rows;
            if("METHOD".equals(req.getDeliveryView())) {
                var row=values(entry.getValue());row.put("detailScope",AnalyticsDetailsDtos.Scope.builder().mode("ALL").build());rows=List.of(row);
            } else rows=req.getPrimaryY()==AnalyticsQueryRequest.PrimaryY.COMPANY?companyRows(entry.getValue(),req):productRows(entry.getValue(),req);
            for(var row:rows) {
                var scope=(AnalyticsDetailsDtos.Scope)row.get("detailScope");scope.setDeliveryMethod(entry.getKey());
                row.put("deliveryKey",entry.getKey());row.put("deliveryName",deliveryName(entry.getValue().get(0).order));
                row.put("primaryKey",scope.getMode()+":"+scope.getCompanyId()+":"+scope.getStandard()+":"+scope.getPath());
                row.put("primaryLabel",req.getPrimaryY()==AnalyticsQueryRequest.PrimaryY.COMPANY?row.get("companyName"):row.get("type")+" · "+row.get("label"));result.add(row);
            }
        }
        // The same company may appear under multiple methods; always retain its ID in chart labels.
        if(req.getPrimaryY()==AnalyticsQueryRequest.PrimaryY.COMPANY && "COMPOSITION".equals(req.getDeliveryView()))
            result.forEach(row->row.put("primaryLabel",row.get("companyName")+" (#"+(row.get("companyId")==null?"미지정":row.get("companyId"))+")"));
        return result;
    }
    private AnalyticsQueryResponse.ChartData deliveryChart(List<Map<String,Object>> rows,AnalyticsQueryRequest req,List<Atom> atoms,boolean print) {
        AnalyticsMetric metric=AnalyticsMetric.valueOf(req.getChartMetrics().get(0));String key=metric.key();
        Map<String,List<Map<String,Object>>> grouped=rows.stream().collect(Collectors.groupingBy(r->String.valueOf(r.get("primaryKey")),LinkedHashMap::new,Collectors.toList()));
        // Task/site counts are distinct sets; compute primary totals from the original atoms.
        Map<String,Long> uniqueTotals=new LinkedHashMap<>();
        for(var row:req.getPrimaryY()==AnalyticsQueryRequest.PrimaryY.COMPANY?companyRows(atoms,req):productRows(atoms,req)) {
            var scope=(AnalyticsDetailsDtos.Scope)row.get("detailScope");uniqueTotals.put(scope.getMode()+":"+scope.getCompanyId()+":"+scope.getStandard()+":"+scope.getPath(),number(row.get(key)));
        }
        Comparator<Map.Entry<String,List<Map<String,Object>>>> compare=Comparator.comparingLong(e->uniqueTotals.getOrDefault(e.getKey(),0L));
        if("desc".equals(req.getChartSortDir()))compare=compare.reversed();
        var selected=grouped.entrySet().stream().sorted(compare.thenComparing(Map.Entry::getKey)).limit(req.getChartLimit()).toList();
        List<String> methods=rows.stream().map(r->String.valueOf(r.get("deliveryKey"))).distinct().sorted().toList();
        String[] colors={"#2563eb","#0d9488","#d97706","#9333ea","#e11d48","#475569","#0284c7","#65a30d"};
        List<AnalyticsQueryResponse.ChartSeries> series=new ArrayList<>();
        for(int i=0;i<methods.size();i++) {
            String method=methods.get(i),label=rows.stream().filter(r->method.equals(r.get("deliveryKey"))).map(r->String.valueOf(r.get("deliveryName"))).findFirst().orElse(method);
            series.add(AnalyticsQueryResponse.ChartSeries.builder().key(method).label(label).unit(metric.unit()).color(colors[i%colors.length])
                .values(selected.stream().map(e->(Number)e.getValue().stream().filter(r->method.equals(r.get("deliveryKey"))).mapToLong(r->number(r.get(key))).sum()).toList()).build());
        }
        var chart=AnalyticsQueryResponse.ChartData.builder().title(metric.label()+" · 배송수단 구성").type(req.getChartType().toLowerCase(Locale.ROOT)).stacked(false)
            .labels(selected.stream().map(e->String.valueOf(e.getValue().get(0).get("primaryLabel"))).toList()).series(series).values(selected.stream().map(e->(Number)uniqueTotals.getOrDefault(e.getKey(),0L)).toList())
            .unit(metric.unit()).valueKey(key).totalPoints(grouped.size()).note("전체 "+grouped.size()+"개 업체/제품 중 "+selected.size()+"개 · 색상은 배송수단 · Task 수는 수단 간 중복될 수 있으며 전체 합계는 중복 제거 · 표와 합계는 전체 포함").build();
        if(print){var pages=AnalyticsChartRenderer.pages(chart);chart.setSvgPages(pages);chart.setSvg(pages.isEmpty()?null:pages.get(0));}return chart;
    }
    private record Atom(Order order, CompanyInfo company, ProductOptionNormalized norm, long sales, long supplyAmount, long vatAmount, AnalyticsSiteGrouping.Info site, AnalyticsDeliveryPolicy.Classification delivery, boolean recognized) {}
    private record MethodKey(Long id,String name) {}
    private record CompanyInfo(Long id,String name,String province,String city,String district) {
        Long getId(){return id;}String getCompanyName(){return name;}String getDoName(){return province;}String getSiName(){return city;}String getGuName(){return district;}
    }
    private record Totals(long sales, long count, long qty, Map<String, Long> values) {}
    private record Key(String type, List<String> path) {}
    private record Group(Key key, String label) {}

    /** Annual comparison only; original queries, normalization and totals are reused unchanged. */
    public AnnualComparisonData annualSource(com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonRequest input,
            LocalDate from, LocalDate to, boolean includeDetails) {
        AnalyticsQueryRequest request = new AnalyticsQueryRequest();
        request.setPrimaryY(AnalyticsQueryRequest.PrimaryY.COMPANY);
        request.setFromDate(from); request.setToDate(to); request.setKeyword(input.getCompanyKeyword());
        request.setRecordKinds(input.getRecordKinds()); request.setMetrics(List.of(input.getMetric()));
        AnalyticsQueryRequest normalized = normalize(request, false);
        List<Atom> atoms = loadAtoms(normalized);
        List<AnnualComparisonData.Item> items = new ArrayList<>();
        for (int i = 0; i < atoms.size(); i++) {
            Atom atom = atoms.get(i);
            Map<String, AnnualComparisonData.Group> groups = new LinkedHashMap<>();
            Group company = companyGroup(atom);
            groups.put("COMPANY", AnnualComparisonData.group(company.label +
                    (atom.company == null ? "" : " (#" + atom.company.getId() + ")"),
                    "COMPANY", company.key.path.get(0)));
            for (String level : List.of("CATEGORY", "SERIES", "PRODUCT", "COLOR")) {
                Group group = productGroup(atom, level, true);
                List<String> keys = new ArrayList<>(); keys.add(group.key.type); keys.addAll(group.key.path);
                groups.put(level, AnnualComparisonData.group(group.label, keys.toArray(String[]::new)));
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            if (includeDetails) {
                detail.put("id", atom.order.getId()); detail.put("date", atom.order.getCreatedAt().toLocalDate());
                detail.put("company", groups.get("COMPANY").label()); detail.put("product", display(atom.norm.getProduct()));
                detail.put("category", display(atom.norm.getTop())); detail.put("status", atom.order.getStatus() == null ? "미등록" : atom.order.getStatus().getLabel());
                detail.put("quantity", atom.order.getQuantity()); detail.put("amount", atom.sales);
            }
            items.add(new AnnualComparisonData.Item(i, atom.order.getId(), atom.order.getCreatedAt().toLocalDate(), Map.copyOf(groups), detail));
        }
        LocalDateTime first = analyticsOrderRepository.findEarliestAnalyticsDate();
        return new AnnualComparisonData(first == null ? null : first.toLocalDate(), List.copyOf(items),
                selected -> Map.copyOf(totals(selected.stream().map(item -> atoms.get(item.ordinal())).toList()).values));
    }
}
