package com.dev.HiddenBATHAuto.orderv2.service.order;

import java.util.*;

/** The same Order-level keyword condition is shared by the list, cards and exports. */
public record V2ManagementOrderKeyword(String pattern, Set<String> fields, boolean and) {
    public static final List<String> FIELD_ORDER = List.of("company", "requester", "product", "address");
    public static V2ManagementOrderKeyword of(String keyword, String selected, String match) {
        Set<String> fields = new LinkedHashSet<>();
        if (selected == null) fields.addAll(List.of("company", "requester"));
        else for (String field : selected.split(",")) {
            String key = field.trim();
            if (key.isEmpty()) continue;
            if (!FIELD_ORDER.contains(key)) throw new IllegalArgumentException("지원하지 않는 키워드 검색 항목입니다: " + key);
            fields.add(key);
        }
        String mode = match == null || match.isBlank() ? "OR" : match.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("AND", "OR").contains(mode)) throw new IllegalArgumentException("키워드 검색 방식은 OR 또는 AND로 선택해 주세요.");
        String value = keyword == null ? "" : keyword.trim();
        if (!value.isEmpty() && fields.isEmpty()) throw new IllegalArgumentException("키워드를 검색할 항목을 한 개 이상 선택해 주세요.");
        String pattern = value.isEmpty() ? null : "%" + value.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return new V2ManagementOrderKeyword(pattern, Collections.unmodifiableSet(fields), mode.equals("AND"));
    }
    public String csv() { return String.join(",", FIELD_ORDER.stream().filter(fields::contains).toList()); }
    public boolean company() { return fields.contains("company"); }
    public boolean requester() { return fields.contains("requester"); }
    public boolean product() { return fields.contains("product"); }
    public boolean address() { return fields.contains("address"); }
    /** Search badges use every address component searched in JPQL, including legacy short roads. */
    public static String addressText(com.dev.HiddenBATHAuto.orderv2.model.task.Order order) {
        if (order == null) return "";
        boolean site = order.hasMeaningfulSiteDeliveryAddress();
        String[] parts = site
            ? new String[]{order.getSiteZipCode(), order.getSiteDoName(), order.getSiteSiName(), order.getSiteGuName(), order.getSiteRoadAddress(), order.getSiteJibunAddress(), order.getSiteDetailAddress()}
            : new String[]{order.getZipCode(), order.getDoName(), order.getSiName(), order.getGuName(), order.getRoadAddress(), order.getJibunAddress(), order.getDetailAddress()};
        return Arrays.stream(parts).map(com.dev.HiddenBATHAuto.orderv2.utils.DeliveryAddressNormalizationUtil::cleanAddressComponent)
            .filter(p -> !p.isBlank()).collect(java.util.stream.Collectors.joining(" "));
    }

    // Site presence follows Order.hasMeaningfulSiteDeliveryAddress(), regardless of method name.


    public static final String ADDRESS = "v2address(o.siteDoName,o.siteSiName,o.siteGuName,o.siteRoadAddress,o.siteDetailAddress,o.siteZipCode,o.siteJibunAddress,o.zipCode,o.doName,o.siName,o.guName,o.roadAddress,o.jibunAddress,o.detailAddress) like :keywordPattern escape '!'";
    public static final String ADDRESS_SQL = "lower(case when (trim(replace(replace(replace(replace(replace(replace(lower(coalesce(?1,'')),'－','-'),'—','-'),'–','-'),'−','-'),'-',''),' ',' ')) not in ('','없음','null','미입력','해당없음','해당 없음') or trim(replace(replace(replace(replace(replace(replace(lower(coalesce(?2,'')),'－','-'),'—','-'),'–','-'),'−','-'),'-',''),' ',' ')) not in ('','없음','null','미입력','해당없음','해당 없음') or trim(replace(replace(replace(replace(replace(replace(lower(coalesce(?3,'')),'－','-'),'—','-'),'–','-'),'−','-'),'-',''),' ',' ')) not in ('','없음','null','미입력','해당없음','해당 없음') or trim(replace(replace(replace(replace(replace(replace(lower(coalesce(?4,'')),'－','-'),'—','-'),'–','-'),'−','-'),'-',''),' ',' ')) not in ('','없음','null','미입력','해당없음','해당 없음') or trim(replace(replace(replace(replace(replace(replace(lower(coalesce(?5,'')),'－','-'),'—','-'),'–','-'),'−','-'),'-',''),' ',' ')) not in ('','없음','null','미입력','해당없음','해당 없음')) then concat(coalesce(?6,''),' ',coalesce(?1,''),' ',coalesce(?2,''),' ',coalesce(?3,''),' ',coalesce(?4,''),' ',coalesce(?7,''),' ',coalesce(?5,'')) else concat(coalesce(?8,''),' ',coalesce(?9,''),' ',coalesce(?10,''),' ',coalesce(?11,''),' ',coalesce(?12,''),' ',coalesce(?13,''),' ',coalesce(?14,'')) end)";
    private static final String COMPANY = "lower(coalesce(company.companyName,'')) like :keywordPattern escape '!'";
    private static final String REQUESTER = "lower(coalesce(requester.name,'')) like :keywordPattern escape '!'";
    private static final String PRODUCT = "lower(coalesce(filterItem.productName,'')) like :keywordPattern escape '!'";
    public static final String QUERY = "select o " + V2ManagementOrderKeyword.FILTER;
    public static final String FILTER = """
        from Order o
        left join o.orderItem filterItem
        left join o.task t
        left join t.requestedBy requester
        left join requester.company company
        left join o.productCategory category
        left join o.deliveryMethod filterMethod
        where (:orderIdFrom is null or o.id >= :orderIdFrom)
          and (:orderIdTo is null or o.id <= :orderIdTo)
          and (:productName is null or lower(filterItem.productName) like lower(concat('%',:productName,'%')))
          and (:keywordPattern is null or
        """ + "(:keywordAnd = false and ((:searchCompany = true and " + COMPANY + ") or (:searchRequester = true and " + REQUESTER + ") or (:searchProduct = true and " + PRODUCT + ") or (:searchAddress = true and " + ADDRESS + "))) or "
        + "(:keywordAnd = true and (:searchCompany = false or " + COMPANY + ") and (:searchRequester = false or " + REQUESTER + ") and (:searchProduct = false or " + PRODUCT + ") and (:searchAddress = false or " + ADDRESS + "))) " + """
          and (:productCategoryId is null or category.id = :productCategoryId)
          and (:deliveryMethodId is null or filterMethod.id = :deliveryMethodId)
          and (:mirrorCuttingOnly = false or o.mirrorCuttingProduct = true)
          and (:status is null or o.status = :status)
          and (:standard is null or o.standard = :standard)
          and ((:dateCriteria = 'order' and (:startDateTime is null or o.createdAt >= :startDateTime) and (:endDateTime is null or o.createdAt <= :endDateTime))
            or (:dateCriteria = 'delivery' and (:startDateTime is null or o.preferredDeliveryDate >= :startDateTime) and (:endDateTime is null or o.preferredDeliveryDate <= :endDateTime))
            or :dateCriteria = 'all')
        """;
}
