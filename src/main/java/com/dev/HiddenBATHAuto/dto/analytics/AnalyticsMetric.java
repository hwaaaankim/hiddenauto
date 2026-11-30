package com.dev.HiddenBATHAuto.dto.analytics;

/** Shared definitions for analytics table, graph and report/export columns. */
public enum AnalyticsMetric {
    TASK_GROUP_COUNT("taskGroupCount", "Task 수", "건", "조회 범위의 서로 다른 발주묶음(Task) 수입니다. 한 Task에 제품 A 1개와 B 2개가 있으면 Task 1건·주문 2건·수량 3개입니다. 같은 Task가 여러 수단·제품·담당자 행에 걸치면 행별 Task 수의 합은 전체 Task 수보다 클 수 있습니다. 전체 합계는 중복을 제거해 다시 계산합니다."),
    DELIVERY_COUNT("deliveryCount", "배송대상 주문건수", "건", "배송수단이 지정된 Order 1개를 1건으로 셉니다. 수량 2개의 Order도 1건이며, 방문·화물·택배도 각 수단의 주문 1건입니다. 미배송·수단 미지정은 제외하여 별도 집계합니다. 아직 배송 전인 주문도 포함하며 실제 방문 횟수가 아닙니다."),
    DELIVERY_DONE_COUNT("deliveryDoneCount", "배송완료 주문건수", "건", "배송대상 주문 중 현재 배송완료(DELIVERY_DONE) 상태인 Order 수입니다. 생산완료·출고완료는 배송완료로 추정하지 않습니다. 조회 발주기간의 현재 상태이며 실제 배송완료일 기준 실적이 아닙니다."),
    DELIVERY_PENDING_COUNT("deliveryPendingCount", "배송 미완료 주문건수", "건", "배송대상 주문건수에서 현재 배송완료 주문건수를 뺀 값입니다. 생산대기를 포함하며 미배송·수단 미지정은 제외합니다."),
    NON_DELIVERY_COUNT("nonDeliveryCount", "미배송·수단 미지정 건수", "건", "배송수단이 미배송이거나 미지정·이름 미등록인 Order 수입니다. 주문건수 = 배송대상 주문건수 + 이 건수이며 담당자 배송실적으로 추정하지 않습니다."),
    DIRECT_DELIVERY_COUNT("directDeliveryCount", "직배송 주문건수", "건", "직배송 수단의 Order 수입니다. 현재 담당자별 배정 건수를 비교하며 수량·방문 횟수·배송완료 건수와 구분합니다."),
    SITE_DELIVERY_COUNT("siteDeliveryCount", "현장건수", "건", "현장배송 주문 중 현재 출고일(날짜)·실제 배송지(상세주소 포함)·배송수단 ID·현재 담당자 ID가 모두 같은 주문을 1건으로 묶습니다. Task·업체는 묶음 조건이 아닙니다. 제품 1/2/3개가 3개의 Order여도 네 조건이 같으면 현장 1건·주문 3건·순수량 6개입니다. 조회는 발주일 범위이며 묶는 날짜는 출고일입니다. 정보 부족 주문은 현장건수에서 제외하고 확인필요로 안내합니다. 제품·업체·발주기간별 행의 현장건수는 중복될 수 있어 전체 합계는 원본에서 다시 계산합니다."),
    SITE_ORDER_COUNT("siteOrderCount", "현장배송 주문건수", "건", "현장배송 수단의 Order 수입니다. 현장건수와 달리 같은 현장에 제품별 주문이 3개면 3건입니다. 날짜·주소·담당자 미지정 주문도 주문건수와 수량에는 포함합니다."),
    SITE_UNRESOLVED_COUNT("siteUnresolvedOrderCount", "현장 집계 확인필요 주문", "건", "출고일·실제 배송지·수단 식별정보·현재 담당자가 부족해 같은 현장인지 확인할 수 없는 현장배송 Order 수입니다. 현장건수에 임의로 합치거나 개별 현장으로 추정하지 않습니다. 상세에서 부족한 항목을 확인해 주세요."),
    SALES("sales", "매출 합계 · 대기 제외", "원", "생산완료·출고완료·배송완료 상태인 품목의 부가세 포함 상품 금액입니다. 발주일 기준이며 생산완료 전 금액과 취소·배송·포장비를 제외합니다. 회수·조정도 같은 상태 기준과 저장 부호를 적용합니다."),
    SUPPLY_AMOUNT("supplyAmount", "공급가액 · 대기 제외", "원", "생산완료·출고완료·배송완료 품목의 공급가액 합계입니다. 상품 합계가 0원이면 공급가액도 0원으로 보며 생산대기는 별도로 분리합니다."),
    VAT_AMOUNT("vatAmount", "부가세 · 대기 제외", "원", "일반 매출에 반영되는 품목의 상품 금액에서 공급가액을 뺀 값입니다. 일반 매출 = 대기 제외 공급가액 + 대기 제외 부가세입니다."),
    TASK_COUNT("taskCount", "주문건수", "\uac74", "조회된 개별 품목의 전체 건수입니다. 생산대기·유상·0원 반품용·회수·기타 조정을 포함하고 취소는 제외합니다. 대기 제외 매출의 반영 품목 수와는 다를 수 있습니다."),
    QTY("qty", "순수량", "\uac1c", "생산대기를 포함한 조회 품목의 저장 수량 합계입니다. 양수에서 회수 수량을 뺀 값이며, 일반 매출 반영 여부나 생산 요청수량과 구별합니다."),
    PAID_COUNT("paidOrderCount", "유상 주문건수", "건", "수량과 상품 금액이 모두 양수인 개별 품목 건수입니다."),
    PAID_QTY("paidQty", "유상 주문수량", "개", "수량과 상품 금액이 모두 양수인 주문 수량입니다."),
    PAID_SALES("paidSales", "유상 매출 · 대기 제외", "원", "유상 품목 중 생산완료·출고완료·배송완료 상태의 상품 금액입니다. 유상 주문 건수·수량은 생산대기를 포함한 조회 전체를 셉니다."),
    RETURN_COUNT("returnOrderCount", "0원 반품용 건수", "건", "상품 금액이 0원이고 수량이 양수인 반품 대응 제작 품목의 건수입니다."),
    RETURN_QTY("returnQty", "0원 반품용 수량", "개", "상품 금액이 0원이고 수량이 양수인 반품 대응 제작 수량입니다. 생산 요청·완료 수량에 포함합니다."),
    PRODUCTION_REQUEST_QTY("productionRequestQty", "생산 요청수량", "개", "양수 수량 전체입니다. 유상 주문과 0원 반품용을 포함하고 회수는 차감하지 않습니다."),
    PRODUCTION_DONE_QTY("productionDoneQty", "생산 완료수량", "개", "조회한 발주건 중 현재 생산완료·출고완료·배송완료 상태인 양수 수량입니다. 생산 완료일 기준 집계가 아닙니다."),
    PRODUCTION_PENDING_QTY("productionPendingQty", "생산 대기수량", "\uac1c", "생산 요청수량에서 현재 생산 완료수량을 뺀 값입니다. 금액이 있는 대기 품목은 일반 매출에서 제외하고 대기 금액과 대기 포함 합계에 표시합니다. 0원 반품용도 수량에는 포함될 수 있습니다."),
    COLLECTION_COUNT("collectionOrderCount", "회수건수", "건", "수량이 음수인 개별 품목 건수입니다. 상품 금액이 0원이어도 반품용 건수와 중복 집계하지 않습니다."),
    COLLECTION_QTY("collectionQty", "회수수량", "개", "음수 수량의 절댓값 합계입니다. 생산 요청수량과 별도로 표시합니다."),
    COLLECTION_SALES("collectionSales", "회수 금액 · 대기 제외", "원", "회수 품목도 생산완료·출고완료·배송완료 상태부터 일반 매출에 반영합니다. 음수·양수의 저장 금액 부호를 유지하며 생산완료 전 금액은 대기 금액에 포함합니다."),
    ADJUSTMENT_COUNT("adjustmentOrderCount", "기타 조정건수", "건", "수량이 0이거나 양수 수량에 음수 상품 금액이 있는 품목입니다. 유상·반품용·회수와 구별합니다."),
    ADJUSTMENT_QTY("adjustmentQty", "기타 조정수량", "개", "기타 조정 품목의 양수 수량입니다. 생산 요청수량과 유상·0원 반품용 수량의 차이를 확인할 수 있습니다."),
    ADJUSTMENT_SALES("adjustmentSales", "기타 조정금액 · 대기 제외", "원", "수량 0 또는 양수 수량·음수 금액인 품목 중 생산완료·출고완료·배송완료 상태의 저장 금액입니다. 생산완료 전은 대기 금액으로 분리합니다."),
    SALES_INCLUDING_PENDING("salesIncludingPending", "대기 포함 총액", "원", "생산완료 여부와 관계없이 조회 품목의 상품 금액을 합산합니다. 일반 매출 + 생산대기 금액과 일치하며 취소·배송·포장비는 제외합니다."),
    PENDING_SALES("pendingSales", "생산대기 금액", "원", "아직 생산완료·출고완료·배송완료가 아닌 품목의 상품 금액입니다. 회수·차감액도 같은 상태 기준으로 분리하고 저장 부호를 유지합니다. 상태 미등록도 완료 확인 전 금액으로 포함합니다."),
    SUPPLY_INCLUDING_PENDING("supplyIncludingPending", "공급가액 · 대기 포함", "원", "생산대기를 포함한 품목 공급가액의 합계입니다. 일반 공급가액 + 대기 공급가액과 일치합니다. 상품 금액 0원인 품목은 공급가액도 0원입니다."),
    VAT_INCLUDING_PENDING("vatIncludingPending", "부가세 · 대기 포함", "원", "생산대기를 포함한 상품 금액에서 해당 공급가액을 뺀 금액의 합계입니다. 대기 포함 총액 = 대기 포함 공급가액 + 대기 포함 부가세입니다."),
    PENDING_SUPPLY_AMOUNT("pendingSupplyAmount", "생산대기 공급가액", "원", "생산완료 전 품목의 공급가액을 분리한 금액입니다. 대기 금액을 세금 전 금액과 부가세로 나누어 볼 수 있습니다."),
    PENDING_VAT_AMOUNT("pendingVatAmount", "생산대기 부가세", "원", "생산대기 상품 금액에서 대기 공급가액을 뺀 금액입니다. 일반 매출에 반영된 부가세와 구분해서 봅니다.");

    private final String key;
    private final String label;
    private final String unit;
    private final String help;
    AnalyticsMetric(String key, String label, String unit, String help) { this.key=key; this.label=label; this.unit=unit; this.help=help; }
    public String key() { return key; }
    public String label() { return label; }
    public String unit() { return unit; }
    public String help() { return help; }
    public static AnalyticsMetric forKey(String key) {
        for (AnalyticsMetric metric : values()) if (metric.key.equals(key)) return metric;
        return null;
    }
}
