package com.dev.HiddenBATHAuto.dto.analytics;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
public class AnnualComparisonRequest {
    private List<Integer> years;
    private Integer baseYear;
    private Integer comparisonYear;
    private String view = "MONTHLY";
    private String periodMode = "CLOSED_MONTHS";
    private int fromMonth = 1;
    private int toMonth = 12;
    private int selectedMonth;
    private String metric;
    private String dimension = "COMPANY";
    private String companyKeyword = "";
    private List<String> recordKinds = List.of("PAID", "RETURN", "COLLECTION", "ADJUSTMENT");
    private List<String> statuses = List.of("REQUESTED", "IN_PROGRESS", "COMPLETED");
    private String charge = "ALL";
    private String payment = "ALL";
    private String handler = "ALL";
    private String category = "ALL";
    private String reason = "ALL";
    private Map<String, String> scopes = Map.of();
    private String sort = "VALUE_DESC";
    private int page;
    private int size = 50;

    public AnnualComparisonRequest copy() {
        AnnualComparisonRequest r = new AnnualComparisonRequest();
        r.years = years == null ? null : new ArrayList<>(years); r.baseYear = baseYear; r.comparisonYear = comparisonYear;
        r.view = view; r.periodMode = periodMode; r.fromMonth = fromMonth; r.toMonth = toMonth; r.selectedMonth = selectedMonth;
        r.metric = metric; r.dimension = dimension; r.companyKeyword = companyKeyword;
        r.recordKinds = recordKinds == null ? null : new ArrayList<>(recordKinds);
        r.statuses = statuses == null ? null : new ArrayList<>(statuses);
        r.charge = charge; r.payment = payment; r.handler = handler; r.category = category; r.reason = reason;
        r.scopes = scopes == null ? null : new LinkedHashMap<>(scopes); r.sort = sort; r.page = page; r.size = size;
        return r;
    }
}
