"use strict";
(function(global){
const TOPICS = {
  "basics": {
    "title": "분석 화면, 이렇게 시작해 보세요",
    "intro": "먼저 궁금한 질문 하나를 정하고, 비교할 대상과 숫자를 고르면 됩니다. 표의 항목은 집계 결과이고 그래프는 그중 선택한 숫자를 비교해 보여줍니다.",
    "steps": [
      "기간을 정합니다. 매출은 발주일, AS는 신청일 기준입니다.",
      "누구 또는 무엇을 비교할지 고릅니다. 예: 업체별, 제품 대분류별, AS 사유별.",
      "표에 필요한 지표를 추가합니다. 금액·건수·수량은 서로 다른 숫자입니다.",
      "그래프에서 비교할 지표를 고르고 조회합니다. 이름이나 숫자만으로 판단하기 어려우면 상세 내역을 확인합니다."
    ],
    "example": "“매출이 큰 업체가 주문도 많은가?” → 업체별 + 일반 매출 + 전체 건수. 두 지표의 축 단위가 다르므로 막대 높이를 직접 나누지 않고 실제 숫자를 읽습니다.",
    "tips": [
      "매출의 일반 금액은 생산대기를 제외합니다. 대기 금액과 대기 포함 합계가 별도로 표시됩니다.",
      "AS 접수가 많은 업체가 반드시 고장률이 높은 업체는 아닙니다. 판매량이 많아 접수가 많을 수도 있습니다."
    ],
    "related": [
      "rows",
      "metrics",
      "sales-basis",
      "as-basis"
    ]
  },
  "rows": {
    "title": "대상·행 기준과 지표의 차이",
    "intro": "대상·행 기준은 “누구끼리 묶을지”, 지표는 “무엇을 얼마나 셀지”입니다.",
    "steps": [
      "업체별은 같은 업체의 품목 또는 AS 신청을 합칩니다.",
      "제품별은 대분류·시리즈·제품·색상처럼 원하는 수준으로 묶습니다. 담당자별 보기에서는 담당자별 전체를 비교하고 품목은 상세에서 확인합니다.",
      "AS는 담당자·업체·대분류·사유·처리·비용·수납을 행 시작 기준으로 고르고, 보조 항목을 최대 2개까지 더할 수 있습니다."
    ],
    "example": "업체별 + 매출이면 업체당 금액 한 줄입니다. AS에서 업체 → 대분류 → 사유를 고르면 “어느 업체의 어떤 제품에서 어떤 문제가 접수되는지” 나누어 볼 수 있습니다.",
    "tips": [
      "이름이 같아도 업체번호가 다른 업체는 합치지 않습니다.",
      "항목을 자세히 나눌수록 행이 늘어납니다. 전체 경향을 먼저 본 뒤 필요한 부분을 좁혀 보세요."
    ],
    "related": [
      "as-dimensions",
      "as-handlers",
      "shipping-handlers",
      "shipping",
      "metrics"
    ]
  },
  "metrics": {
    "title": "표 지표와 그래프 지표 고르기",
    "intro": "표에는 필요한 숫자를 추가하고, 그래프에는 그중 비교할 숫자를 고릅니다. 그래프 선택은 집계 금액을 바꾸지 않습니다.",
    "steps": [
      "표 지표 추가·삭제에서 필요한 지표를 고릅니다.",
      "그래프 지표는 표에 있는 항목 중 최대 8개입니다. 매출의 기준 지표 1개도 이 개수에 포함됩니다.",
      "8개를 선택하면 선택하지 않은 항목만 비활성화됩니다. 선택한 항목을 하나 해제하면 다시 추가할 수 있습니다.",
      "처음에는 2~4개를 비교하고, 더 자세히 볼 때 지표를 늘리는 편이 읽기 쉽습니다."
    ],
    "example": "일반 매출 + 생산대기 금액 + 대기 포함 합계를 비교하면 완료된 금액과 아직 대기 중인 금액을 구분할 수 있습니다. 일반 매출과 대기 금액을 더한 값이 대기 포함 합계입니다.",
    "tips": [
      "세 가지 금액을 다시 모두 더하면 중복입니다. 그래프에 함께 보인다고 해서 합산하는 값은 아닙니다.",
      "표에서 지표를 삭제하면 그래프에서도 빠집니다. 현장건수·주문건수·순수량은 서로 다른 기준의 숫자이며 각 지표 옆 설명을 확인해 주세요."
    ],
    "related": [
      "units",
      "sales-basis",
      "shipping"
    ]
  },
  "units": {
    "title": "원·건·개의 축을 읽는 방법",
    "intro": "금액, 건수, 수량은 크기를 그대로 비교할 수 없어 단위별로 독립된 축을 사용합니다.",
    "example": "매출 1,000,000원과 주문 10건의 선이 비슷한 높이에 보여도 두 수가 같다는 뜻은 아닙니다. 해당 색상의 범례와 원·건·개 축, 마우스 도움말의 실제 숫자를 함께 읽으세요.",
    "tips": [
      "같은 단위의 지표는 같은 축을 사용합니다.",
      "금액은 높은데 주문건수가 적다면 한 품목당 금액이 큰 거래일 수 있습니다. 품목·수량 상세로 원인을 확인하세요.",
      "엑셀·보고서는 단위별 그래프로 나누어 같은 항목과 숫자를 보여줍니다."
    ],
    "related": [
      "chart-type",
      "chart-range",
      "metrics"
    ]
  },
  "period": {
    "title": "기간은 어떤 날짜를 기준으로 하나요?",
    "intro": "매출은 발주일, AS는 신청일 기준입니다. 시작일과 종료일의 하루 전체를 포함합니다.",
    "steps": [
      "최근 현황은 이번 달·최근 7일로 시작합니다.",
      "전체 기간은 저장된 이력을 폭넓게 살펴볼 때 사용합니다.",
      "일별은 하루 변화를, 주별은 요일 편차를 줄인 흐름을, 월별은 장기 추세를 볼 때 사용합니다."
    ],
    "example": "11월 발주를 조회했을 때, 그 주문이 12월에 생산완료됐다면 다시 조회하는 시점의 상태에 따라 11월 발주의 일반 매출 반영 여부가 달라집니다. 12월 생산완료일 기준 매출 보고서는 아닙니다.",
    "tips": [
      "생산·AS 완료 여부와 수납 표시는 현재 저장 상태입니다. 과거 조회 화면이 고정된 결산 장부는 아닙니다.",
      "주별은 월요일 시작입니다. 주 중간부터 조회하면 입력한 기간 안의 건만 포함합니다."
    ],
    "related": [
      "sales-basis",
      "as-basis",
      "trend"
    ]
  },
  "trend": {
    "title": "기간 추이와 항목별 비교",
    "intro": "항목별 비교는 업체·제품·사유끼리 비교하고, 기간 추이는 선택한 대상 전체의 날짜별 합계를 보여줍니다.",
    "example": "어떤 업체의 AS가 늘어나는지 보려면 업체명을 검색한 뒤 월별 추이와 AS 신청건수를 선택해 보세요.",
    "tips": [
      "기간 추이에서는 보조 행 항목을 함께 나누지 않습니다. 먼저 업체·대분류·사유 필터로 대상을 좁히세요.",
      "빈 기간은 0으로 표시합니다. 표시 범위를 줄이면 추이는 최근 구간을 보여줍니다.",
      "너무 긴 기간은 월별로 묶으면 읽기 쉽습니다."
    ],
    "related": [
      "period",
      "chart-range",
      "as-filters"
    ]
  },
  "shipping": {
    "title": "기본 배송 지표와 수단별 상세 조회",
    "intro": "기본 표에는 현장건수·주문건수·순수량을 함께 표시하고, 수단별 내역은 상세팝업으로 모았습니다.",
    "steps": [
      "업체별 또는 제품별을 선택하고 기간과 필터로 조회 대상을 정합니다.",
      "현장건수와 주문건수·수량을 비교합니다. 현장건수만 현장배송에 한정된 지표입니다.",
      "상세보기에서 배송수단별 내역을 펼치고, 필요한 수단 또는 현장으로 좁힙니다.",
      "배송 담당자별 보기에서는 직배송·현장배송을 포함한 담당자별 주문건수·수량과 현장배송의 현장건수를 비교합니다."
    ],
    "example": "한 업체가 현장배송 주문 3건과 택배 주문 2건을 주문했다면 기본 주문건수는 5건입니다. 현장건수는 세 현장배송 주문의 네 가지 묶음 조건에 따라 계산하며, 택배 2건은 상세의 수단별 내역에서 확인합니다.",
    "tips": [
      "배송수단 필터를 사용하면 전체 조회 대상 자체가 해당 수단으로 좁혀집니다. 모든 수단의 주문건수를 보려면 필터를 전체로 둡니다.",
      "현장건수는 금액이나 수량을 나누어 계산하지 않습니다."
    ],
    "related": [
      "shipping-sites",
      "shipping-filter",
      "details"
    ]
  },
  "shipping-filter": {
    "title": "배송수단 필터를 사용하면 무엇이 달라지나요?",
    "intro": "필터는 현재 조회에 포함할 Order 자체를 선택합니다. 표의 현장건수·주문건수·수량·금액·그래프·출력에 같은 조건을 적용합니다.",
    "steps": [
      "전체를 선택하면 모든 수단의 주문을 조회합니다.",
      "특정 수단을 선택하면 그 수단의 주문만 포함됩니다.",
      "수단별 전체 비교는 상세팝업의 배송수단별 내역을 사용합니다."
    ],
    "example": "택배만 선택하면 주문건수·수량에는 택배 주문만 포함되고 현장건수는 0건입니다. 전체로 바꾸면 모든 주문과 현장배송 묶음을 함께 봅니다.",
    "tips": [
      "담당자 필터·담당자별 보기는 직배송·현장배송 범위에만 적용됩니다.",
      "미지정 수단을 현장배송으로 추정하지 않습니다."
    ],
    "related": [
      "shipping-sites",
      "shipping-handlers"
    ]
  },
  "sales-basis": {
    "title": "일반 매출·생산대기 금액·포함 합계",
    "intro": "일반 매출은 생산완료·출고완료·배송완료 상태인 품목만 반영합니다. 아직 생산완료 전인 금액은 별도로 보여줍니다.",
    "example": "생산완료 품목 100만원, 생산대기 품목 30만원이면 일반 매출 100만원 / 생산대기 금액 30만원 / 대기 포함 합계 130만원입니다.",
    "tips": [
      "회수·차감액도 같은 상태 기준을 적용하며 저장된 금액 부호를 유지합니다. 음수 금액이 대기 중이면 대기 금액도 음수가 될 수 있습니다.",
      "일반 매출의 공급가액과 부가세를 더하면 일반 매출입니다. 대기 금액과 대기 포함 합계도 각각의 공급가액·부가세와 맞습니다.",
      "취소와 배송·포장비는 제외합니다. 상태 미등록은 완료가 확인되지 않아 대기 금액에 포함합니다.",
      "전체 건수·순수량·생산 요청수량은 조회된 품목 전체를 보므로 생산대기 품목도 포함합니다."
    ],
    "related": [
      "sales-types",
      "period",
      "details"
    ]
  },
  "sales-types": {
    "title": "유상 주문·0원 반품용·회수·기타 조정",
    "intro": "같은 품목을 여러 유형으로 중복해서 세지 않도록 수량과 저장된 상품 금액으로 구분합니다.",
    "steps": [
      "유상 주문: 수량과 금액이 모두 양수입니다.",
      "0원 반품용: 수량은 양수이고 상품 금액은 0원입니다. 생산 물량에는 포함될 수 있습니다.",
      "회수: 수량이 음수입니다. 회수수량은 절댓값으로, 순수량에는 음수로 반영합니다.",
      "기타 조정: 수량 0이거나 양수 수량에 음수 금액이 있는 행입니다. 새 상품 종류가 아니라 이런 조합을 구분하는 이름입니다."
    ],
    "tips": [
      "0원 품목은 생산대기 수량에 포함돼도 매출 금액은 0원입니다.",
      "회수·조정의 금액도 생산완료 상태부터 일반 매출에 반영합니다. 저장 금액을 자동으로 반대 부호로 바꾸지 않습니다."
    ],
    "related": [
      "sales-basis",
      "metrics"
    ]
  },
  "chart-type": {
    "title": "어떤 그래프를 고르면 좋을까요?",
    "intro": "세로 막대는 항목 크기를, 가로 막대는 이름이 긴 업체·사유를, 꺾은선은 기간 변화를 보기 좋습니다.",
    "example": "업체명이나 AS 사유가 길면 가로 막대를, 월별 AS 접수 증감을 볼 때는 꺾은선을 선택해 보세요.",
    "tips": [
      "지표를 많이 고르면 막대가 가늘어집니다. 지표를 줄이거나 항목 표시 개수를 줄이면 비교하기 쉽습니다.",
      "범례의 항목을 누르면 화면에서 잠시 숨겨 비교할 수 있습니다. 정식 다운로드 항목을 바꾸려면 그래프 지표 체크를 바꿔 주세요."
    ],
    "related": [
      "metrics",
      "chart-range",
      "units"
    ]
  },
  "chart-range": {
    "title": "표시 범위·순위를 읽는 방법",
    "intro": "표시 개수는 그래프에 그릴 업체·제품·기간의 개수입니다. 그래프 지표 선택 개수와는 다릅니다.",
    "example": "상위 10개와 지표 3개를 고르면, 항목 10개에 대해 세 종류의 숫자를 비교합니다.",
    "tips": [
      "항목별 비교는 첫 그래프 지표를 기준으로 순위를 정합니다. 다른 지표가 같은 상위 순서를 갖는다는 뜻은 아닙니다.",
      "그래프는 일부 항목만 보여도 표 합계와 엑셀·보고서는 조회 전체 범위입니다.",
      "매출은 큰 값/작은 값 순서를 바꿀 수 있고, 기간 추이는 날짜 순서입니다."
    ],
    "related": [
      "sort",
      "metrics",
      "exports"
    ]
  },
  "sort": {
    "title": "정렬과 페이지",
    "intro": "정렬은 표의 행 순서입니다. 열 제목이나 정렬 설정으로 금액·건수·이름 순서를 바꿀 수 있습니다.",
    "tips": [
      "오름차순은 작은 값부터, 내림차순은 큰 값부터입니다. 음수 회수 금액이 있으면 오름차순에서 먼저 나올 수 있습니다.",
      "페이지를 바꾸거나 더 불러오기를 눌러도 전체 합계는 그대로입니다.",
      "표의 정렬과 그래프의 기준 지표·표시 순서는 별도 설정입니다."
    ],
    "related": [
      "chart-range",
      "details",
      "exports"
    ]
  },
  "search": {
    "title": "검색으로 대상을 좁히기",
    "intro": "업체별은 업체명·번호로, 제품별은 분류·시리즈·제품·색상으로 대상을 좁힙니다. AS는 업체명 또는 업체번호를 검색합니다.",
    "example": "전체 현황을 본 뒤 특정 업체명을 입력하고 같은 지표로 다시 조회하면 그 업체의 구성과 추이를 자세히 볼 수 있습니다.",
    "tips": [
      "검색어·필터를 바꾸면 합계의 대상도 바뀝니다. 0건이면 기간·상태·수단·검색어를 하나씩 줄여 보세요.",
      "설정만 바꾼 상태와 조회가 끝난 상태를 구분해 주세요. 다운로드는 조회한 조건을 기준으로 합니다."
    ],
    "related": [
      "rows",
      "as-filters"
    ]
  },
  "address": {
    "title": "지역과 시간대 조건",
    "intro": "업체별의 지역은 업체 등록 주소, 시간대는 발주가 등록된 시간으로 대상을 좁힙니다.",
    "example": "특정 지역 업체의 발주가 오전과 오후 중 언제 많은지 비교할 수 있습니다.",
    "tips": [
      "배송지 주소를 분석하는 기능과는 기준이 다릅니다. 지역 필터는 업체 주소입니다.",
      "0~23시 범위에서 구간을 지정합니다. 예: 9~12시는 9시부터 12시까지 등록된 발주를 포함합니다."
    ],
    "related": [
      "search",
      "period"
    ]
  },
  "as-basis": {
    "title": "AS 분석 숫자의 기준",
    "intro": "AS 신청 한 개를 한 건으로 셉니다. 신청일로 기간을 정하고, 처리·비용·수납은 현재 저장 상태로 확인합니다.",
    "example": "이번 달 신청건수와 미완료건수를 함께 고르면 접수량 중 아직 처리 중인 건이 얼마나 되는지 볼 수 있습니다.",
    "tips": [
      "완료건수는 해당 기간에 신청된 AS 중 지금 완료된 건입니다. 해당 기간에 실제로 처리한 완료일별 실적은 아닙니다.",
      "같은 신청이 사유·업체·상태에 중복 합산되지 않도록 하나의 행 구성에 한 번씩 포함됩니다.",
      "취소·상태 미등록은 필터로 포함할 수 있습니다. 0원은 무상과 금액 미정을 구분할 수 없어 “무상·미정”으로 표시합니다."
    ],
    "related": [
      "as-payment",
      "as-reason",
      "as-dimensions"
    ]
  },
  "as-dimensions": {
    "title": "AS 보조 항목 추가·삭제",
    "intro": "행 시작 기준 뒤에 보조 항목을 최대 2개까지 붙여 원인을 더 자세히 나눕니다.",
    "example": "업체 → 대분류 → 사유: 어떤 업체의 어떤 제품에서 무슨 사유가 많은지 확인합니다. 대분류 → 수납 상태: 제품 분류별 유상 수납 대기 금액을 확인할 수 있습니다.",
    "tips": [
      "같은 항목을 두 번 넣지 않습니다. 2개를 추가하면 추가 버튼이 잠기며, 삭제하면 다시 추가할 수 있습니다.",
      "기간 추이는 날짜별 전체 흐름이므로 보조 행 항목을 함께 사용하지 않습니다. 대신 필터로 대상을 좁히세요."
    ],
    "related": [
      "rows",
      "trend",
      "as-filters"
    ]
  },
  "as-reason": {
    "title": "대분류와 AS 선택 사유",
    "intro": "고객이 신청 화면에서 선택한 대분류·사유로 집계합니다. 상세 설명 문장을 자동으로 추측해 분류하지 않습니다.",
    "example": "슬라이드장과 댐퍼 불량을 선택하고 월별 AS 신청건수를 보면 해당 문제의 접수 흐름을 볼 수 있습니다.",
    "tips": [
      "대분류를 바꾸면 선택 가능한 사유 목록도 바뀝니다. 현재 선택이 맞지 않으면 전체로 돌아갑니다.",
      "과거 자유입력 제목이나 현재 목록과 연결되지 않은 값은 미분류·기존 사유로 남겨 누락을 막습니다. 상세에서 원문을 확인할 수 있습니다.",
      "접수 비중은 고장률이 아닙니다. 판매량·판매 시기·납품 조건을 함께 살펴보세요."
    ],
    "related": [
      "as-basis",
      "as-insights",
      "details"
    ]
  },
  "as-payment": {
    "title": "유상·무상·미정과 수납 상태",
    "intro": "저장 비용이 0원 초과이면 유상, 0원이면 무상·미정입니다. 비용이 없거나 음수이면 확인필요로 구분합니다.",
    "example": "비용 구분을 유상, 수납 상태를 미수납으로 선택하고 미수납 비용을 보면 현재 수납 대기 중인 신청을 찾을 수 있습니다.",
    "tips": [
      "유상 수납완료·미수납은 유상 건에만 적용합니다. 0원과 유상 수납완료를 함께 고르면 일치하는 건이 없습니다.",
      "수납완료 비용은 실제 입금일의 현금 흐름이 아닙니다. 입금일·분할수납액을 구분해 저장하지 않아 신청 기간의 현재 표시 비용으로 봅니다.",
      "수납완료 표시가 있어도 비용이 0원·미등록·음수이면 유상 수납완료 비용으로 합산하지 않습니다. 수납 상태에서 “수납표시 확인필요”를 선택하면 해당 신청만 볼 수 있습니다. 현재 기간에 없으면 전체 기간으로 확인해 보세요."
    ],
    "related": [
      "as-basis",
      "as-filters",
      "details"
    ]
  },
  "as-filters": {
    "title": "AS 조건을 조합하는 방법",
    "intro": "여러 조건을 고르면 모두 일치하는 AS만 남습니다. 화면의 합계도 그 범위로 바뀝니다.",
    "example": "이번 달 + 업체명 + 슬라이드장 + 댐퍼 불량 + 미완료 상태를 고르면 해당 업체의 아직 처리되지 않은 접수를 좁혀 볼 수 있습니다.",
    "tips": [
      "요청됨·진행중·완료 중 필요한 상태를 고르세요. 기본 조회에서는 취소를 제외합니다.",
      "0건이면 오류라고 단정하지 않고, 서로 맞지 않는 비용·수납 조건이나 너무 좁은 기간·사유인지 확인해 보세요."
    ],
    "related": [
      "as-payment",
      "as-reason",
      "search"
    ]
  },
  "as-insights": {
    "title": "접수 집중도와 직전 기간 비교",
    "intro": "어떤 대분류·사유에 접수가 몰리는지와 같은 길이의 직전 기간에 비해 접수가 늘었는지 알려줍니다.",
    "example": "접수가 20건에서 30건으로 늘면 50% 증가입니다. 이전 기간이 0건이면 증가율을 만들 수 없어 건수로 안내합니다.",
    "tips": [
      "건수가 많다는 사실만으로 품질이 나쁘다고 판단하지 않습니다. 판매량과 거래 규모도 영향을 줍니다.",
      "비교하는 두 기간에 같은 현재 상태 필터가 적용됩니다. 미완료만 골랐다면 과거 완료된 신청은 제외될 수 있습니다."
    ],
    "related": [
      "as-reason",
      "period",
      "trend"
    ]
  },
  "details": {
    "title": "합계에 포함된 실제 내역 확인",
    "intro": "표의 숫자·상세보기 또는 매출 요약 금액을 누르면 그 범위에 들어간 실제 품목이나 AS 신청을 확인할 수 있습니다.",
    "tips": [
      "매출 상세는 저장된 대기 포함 금액과 일반 매출 반영액·생산대기 금액을 함께 보여줍니다. 상태를 보면 왜 어느 쪽에 들어갔는지 알 수 있습니다.",
      "일반 매출 숫자를 누르면 반영되는 상태의 품목만, 대기 금액을 누르면 아직 반영 전 품목만 확인합니다.",
      "AS 상세는 선택 사유와 저장된 원문 제목, 비용·수납 상태를 함께 봅니다."
    ],
    "related": [
      "sales-basis",
      "as-basis",
      "exports"
    ]
  },
  "exports": {
    "title": "엑셀·보고서·CSV·이미지의 차이",
    "intro": "엑셀은 추가 계산과 정리, 보고서는 설명·인쇄·공유, CSV는 다른 프로그램으로 옮길 때, 이미지는 현재 그래프를 붙여 넣을 때 좋습니다.",
    "tips": [
      "엑셀·보고서·CSV는 현재 페이지가 아닌 조회 전체 범위입니다. 그래프의 상위 표시 개수와 구분해 주세요.",
      "조건이나 지표를 바꿨다면 재조회한 후 내려받습니다.",
      "원·건·개는 출력에서 단위별 그래프로 나누어 읽을 수 있게 합니다. 선택한 최대 8개 지표의 숫자를 보존합니다.",
      "CSV는 계산 가능한 원본 숫자입니다. 화면·엑셀·보고서는 숫자를 세 자리 콤마로 보여줍니다.",
      "AS 보고서는 내려받은 파일을 열고 “인쇄·PDF로 저장”을 이용할 수 있습니다."
    ],
    "related": [
      "chart-range",
      "units",
      "details"
    ]
  },
  "shipping-counts": {
    "title": "Task·현장·주문·수량의 차이",
    "intro": "Task는 발주묶음, Order는 품목별 주문, 현장은 네 배송 조건으로 묶은 현장배송 대상입니다. 서로 다른 숫자이므로 섞어 더하지 않습니다.",
    "steps": [
      "Task 수는 서로 다른 Task ID의 수입니다. 필요할 때 선택 지표로 추가할 수 있습니다.",
      "현장건수는 출고일·실제 배송지·배송수단·현재 담당자가 모두 같은 현장배송 주문을 묶은 수입니다.",
      "주문건수는 Order 1개당 1건, 순수량은 저장된 수량 합계입니다."
    ],
    "example": "같은 현장 조건의 제품 수량 1·2·3이 별도 주문이면 현장 1건·주문 3건·순수량 6개입니다. Task가 여러 개여도 네 배송 조건이 같으면 한 현장입니다.",
    "tips": [
      "회수 수량은 음수 부호를 유지합니다. 같은 현장의 수량 합계가 0이 되어도 현장 자체를 임의로 지우지 않습니다.",
      "전체 현장 합계는 행별 숫자를 단순 합산하지 않고 고유 현장을 다시 셉니다."
    ],
    "related": [
      "shipping-sites",
      "shipping-handlers",
      "details"
    ]
  },
  "shipping-handlers": {
    "title": "담당자별 현장·주문·수량 비교",
    "intro": "직배송·현장배송을 현재 담당자별로 나누어 봅니다. 현장건수는 현장배송만 네 조건으로 묶고, 주문건수와 순수량은 직배송·현장배송의 조회 주문을 함께 셉니다.",
    "steps": [
      "배송 집계 보기에서 배송 담당자별을 선택합니다.",
      "현장건수·주문건수·순수량 지표를 비교하고 필요하면 지표를 추가합니다.",
      "상세팝업의 담당자 요약이나 현장별 묶음에서 담당자·현장을 좁힙니다."
    ],
    "example": "한 담당자에게 같은 현장의 현장배송 주문 3건과 직배송 주문 2건이 있으면 현장 1건·주문 5건으로 표시합니다. 같은 현장 주소라도 다른 담당자가 배송하면 서로 다른 현장건수입니다.",
    "tips": [
      "동명이인도 직원번호로 구분합니다. 담당자 ID가 현장 묶음 조건에 포함됩니다.",
      "담당자가 빠진 주문은 배정 실적으로 추정하지 않고 현장 집계 확인필요로 안내합니다. 다른 수단에 남은 담당자 값은 배송 담당자 실적으로 붙이지 않습니다.",
      "현재 배정 기준이므로 재배정하면 현장 묶음과 담당자별 수치가 바뀝니다. 과거 실제 처리자 이력이나 배송완료일 실적과는 다릅니다."
    ],
    "related": [
      "shipping-sites",
      "details",
      "exports"
    ]
  },
  "as-handlers": {
    "title": "AS 담당자별 처리현황",
    "intro": "선택한 신청기간에 접수된 AS를 현재 배정된 AS 담당자별로 나누어 전체·완료·미완료 건수를 확인합니다.",
    "steps": [
      "조회 설정에서 “담당자별 처리현황 보기”를 누르면 담당자별 표와 완료·미완료 비교 그래프를 바로 조회합니다.",
      "행 시작 기준을 “AS 담당자별”로 직접 선택하거나 보조 행 항목으로 담당자를 추가할 수도 있습니다.",
      "담당자 필터로 한 명을 선택한 뒤 업체·대분류·사유·비용·수납 조건을 더해 필요한 대상을 좁힙니다.",
      "완료·미완료 숫자를 누르면 그 숫자에 포함된 신청만 상세로 열립니다. 상세 처리 구분에서도 전체·완료·미완료를 바꿀 수 있습니다."
    ],
    "example": "11월 신청 AS 20건 중 현재 완료 15건·진행/요청 5건이면 해당 담당자는 전체 20건·완료 15건·미완료 5건입니다. 상세에서는 업체·제품·사유와 현재 담당자를 확인합니다.",
    "tips": [
      "신청 1개=1건이며 수리 부품 수량이나 방문 횟수가 아닙니다. 취소를 포함하면 전체=완료+미완료+취소입니다.",
      "기간은 신청일 기준입니다. 11월 접수분이 12월에 완료되면 11월 신청분의 현재 완료건수에 반영됩니다. 12월 완료일 실적을 뜻하지 않습니다.",
      "현재 담당자 기준이므로 재배정 시 수치가 바뀝니다. 동명이인은 직원번호로 구분하며 미지정도 별도 포함합니다."
    ],
    "related": [
      "as-basis",
      "as-dimensions",
      "details"
    ]
  },
  "shipping-sites": {
    "title": "현장건수와 주문건수는 어떻게 다른가요?",
    "intro": "현장건수는 현장배송 주문을 현재 출고일·실제 배송지·배송수단·배송담당자로 묶은 수입니다. 네 조건이 모두 같아야 1건이며, 주문건수와 수량은 따로 유지합니다.",
    "steps": [
      "기본 표에서 현장건수·주문건수·순수량을 함께 봅니다. 주문건수와 순수량에는 현재 조회 조건의 모든 배송수단이 포함됩니다.",
      "현장건수 숫자를 누르면 현장별 묶음이 펼쳐집니다. 같은 날짜·주소여도 배송수단 ID나 담당자 ID가 다르면 다른 현장입니다.",
      "현장 행의 상세보기를 누르면 해당 현장에 포함된 업체·제품별 주문과 수량을 확인합니다.",
      "배송수단별 내역에서는 화물·택배·직배송 등을 주문건수와 수량으로 나눠 봅니다. 현장건수는 현장배송에만 표시합니다."
    ],
    "example": "상부장 1개·하부장 2개·슬라이드장 3개가 서로 다른 Order여도 출고일·배송지·수단·담당자가 같으면 현장 1건·주문 3건·순수량 6개입니다.",
    "tips": [
      "배송지에는 동·호수 같은 상세주소도 포함합니다. 공백·시/도 표기 등을 기존 배송주소 규칙으로 정규화하며, 서로 다른 건물번호·동호수가 합쳐지지 않도록 숫자 경계도 구분합니다.",
      "Task·업체는 묶음 조건이 아닙니다. 같은 현장이 여러 업체·제품·발주일 행에 포함될 수 있어 행별 현장건수를 더하면 전체 합계보다 클 수 있습니다. 전체 합계·그래프 순위는 원본에서 중복을 제거합니다.",
      "출고일·실제 주소·수단 식별정보·담당자가 부족한 현장배송 주문은 현장건수에서 제외합니다. 주문건수·수량에는 남기고 확인필요 주문으로 안내합니다.",
      "조회와 추이의 기간은 발주일이고 현장을 묶는 날짜는 출고일입니다. 실제 방문 이력이나 배송완료일 실적은 아닙니다. 날짜·주소·담당자가 수정되면 묶음도 다시 계산합니다.",
      "주소 필터·지역 요약은 업체의 등록주소 기준이고 현장 묶음은 주문의 실제 배송지 기준입니다. 현장건수는 명세서 장수나 배송비 청구 건수를 뜻하지 않습니다."
    ],
    "related": [
      "shipping-handlers",
      "details",
      "exports"
    ]
  }
};
const METRIC_EXAMPLES = {
  "sales": [
    "일반 매출만 업체별로 비교해 실제 생산완료 이후 반영되는 금액을 봅니다.",
    "생산대기 금액·대기 포함 합계와 함께 선택하면 완료 전후 금액을 구분할 수 있습니다."
  ],
  "pendingSales": [
    "발주 금액 중 아직 일반 매출에 반영되기 전 금액이 어느 업체에 몰려 있는지 확인합니다.",
    "일반 매출 + 생산대기 금액 = 대기 포함 합계입니다. 회수·차감 대기도 저장 부호를 유지합니다."
  ],
  "salesIncludingPending": [
    "생산 상태와 관계없이 발주된 상품 금액 전체를 파악할 때 사용합니다.",
    "일반 매출과 함께 보면 생산완료 전 금액이 얼마나 있는지 알 수 있습니다. 이것을 일반 매출에 다시 더하지 않습니다."
  ],
  "supplyAmount": [
    "생산대기를 제외한 매출의 세금 전 공급가액을 업체별로 비교합니다.",
    "부가세와 더하면 일반 매출입니다. 대기 포함 공급가액은 별도 지표입니다."
  ],
  "vatAmount": [
    "일반 매출에 반영된 부가세를 공급가액과 나눠 봅니다.",
    "저장된 상품 금액과 공급가액의 차이를 합산한 값입니다."
  ],
  "taskCount": [
    "몇 번의 품목 주문이 있었는지 업체별로 비교합니다. 한 주문서에 품목 3줄이면 3건입니다.",
    "생산대기도 포함합니다. 일반 매출과 주문 건수의 상태 범위가 다를 수 있으므로 대기 금액도 함께 확인하세요."
  ],
  "qty": [
    "주문 물량에서 회수를 뺀 순수량을 비교합니다. 수량 3개와 회수 -1개이면 순수량은 2개입니다.",
    "생산 요청량은 회수를 차감하지 않으므로 생산 요청수량과 다를 수 있습니다."
  ],
  "productionRequestQty": [
    "유상과 0원 반품용을 포함해 실제 양수 제작 요청 물량을 비교합니다.",
    "금액이 0원이어도 제작 물량은 있을 수 있습니다."
  ],
  "productionDoneQty": [
    "조회한 발주 중 현재 생산완료 단계에 도달한 수량을 봅니다.",
    "선택한 날짜에 생산을 끝낸 실적이 아니라, 그 기간 발주 품목의 현재 상태입니다."
  ],
  "productionPendingQty": [
    "어느 업체·제품의 제작 대기 물량이 많은지 봅니다.",
    "금액이 있는 대기 건은 일반 매출에서 제외하고 대기 금액에 따로 표시합니다. 0원 반품용은 대기 수량이 있어도 금액은 0원입니다."
  ],
  "collectionQty": [
    "회수 물량을 양수 크기로 비교합니다. -2개 회수는 이 지표에서 2개입니다.",
    "순수량에는 -2개로 반영됩니다. 회수 금액의 저장 부호와는 별개입니다."
  ],
  "collectionSales": [
    "생산완료 단계에 도달한 회수 건의 금액을 구분해 봅니다.",
    "생산완료 전 회수 금액은 대기 금액에 들어갑니다. 회수라는 이유로 금액을 자동 반전하지 않습니다."
  ],
  "adjustmentSales": [
    "수량 변화 없이 추가·차감된 금액 등 특이 조합을 일반 제품 금액과 나누어 확인합니다.",
    "회수와 마찬가지로 생산완료 단계부터 일반 매출에 반영합니다."
  ],
  "asCount": [
    "어느 업체·대분류·사유의 AS 신청이 많은지 또는 기간별 접수가 늘었는지 봅니다.",
    "신청 1개를 1건으로 세며, 수리 부품 개수가 아닙니다."
  ],
  "completedCount": [
    "조회한 신청 중 현재 완료된 건수를 신청건수·미완료건수와 비교합니다.",
    "완료일 기준 처리 실적이 아닙니다."
  ],
  "pendingCount": [
    "현재 처리 대기·진행 중인 신청이 어느 업체·사유에 많은지 확인합니다.",
    "업체나 사유별 상세에서 실제 신청을 확인해 우선순위를 정할 수 있습니다."
  ],
  "zeroCount": [
    "비용 0원인 접수 규모를 유상건수와 비교합니다.",
    "무상 확정과 금액 미정을 구분할 수 없어 함께 표시합니다."
  ],
  "unknownCount": [
    "비용이 없거나 음수인 신청을 찾아 확인할 때 사용합니다.",
    "비용 미등록을 무상으로 추정하지 않습니다."
  ],
  "cost": [
    "조회 기간에 신청된 AS의 현재 저장 비용을 업체·분류·사유별로 비교합니다.",
    "매출액이나 해당 기간에 실제 입금된 금액이 아닙니다."
  ],
  "collectedCost": [
    "유상 신청 중 수납완료로 표시된 비용 규모를 봅니다.",
    "실제 입금일·일부 수납액과 구분해 저장하지 않습니다."
  ],
  "uncollectedCost": [
    "현재 유상 수납 대기 금액이 어느 업체에 많은지 확인합니다.",
    "미수납 건수와 함께 보면 소수의 큰 금액인지 많은 소액 신청인지 비교할 수 있습니다."
  ],
  "siteDeliveryCount": [
    "같은 날짜·주소·수단·담당자의 제품 1·2·3개 주문은 현장 1건·주문 3건·순수량 6개입니다.",
    "현장건수는 행별로 중복될 수 있으므로 전체 합계는 다시 계산합니다."
  ],
  "siteOrderCount": [
    "위 예시의 현장배송 Order는 3건입니다. 현장건수 1건과 구별합니다.",
    "확인필요 주문도 주문건수에는 포함합니다."
  ],
  "siteUnresolvedOrderCount": [
    "현장배송인데 출고일이나 주소·담당자가 빠지면 현장건수에 넣지 않고 이 지표로 안내합니다.",
    "상세의 실제 배송지·출고일·부족한 정보 표시를 확인해 주세요."
  ]
};
const registry={sales:[],as:[]};let dialog=null,opener=null;
const element=id=>document.getElementById(id);
const domain=()=>document.body.classList.contains("as-analytics-page")?"as":"sales";
const limit=()=>Number(document.body.dataset.chartLimit)||8;
function node(tag,text,className){const n=document.createElement(tag);if(text!=null)n.textContent=text;if(className)n.className=className;return n;}
function button(topic,label){const b=node("button","?","analytics-guide-button");b.type="button";b.dataset.analyticsHelp=topic;b.setAttribute("aria-label",label||((TOPICS[topic]?.title||"항목 설명")+" 도움말"));b.setAttribute("aria-haspopup","dialog");return b;}
function metricButton(metric,scope){const b=button("metric",metric.label+" 설명");b.__analyticsMetric={...metric,domain:scope||domain()};if(metric.key)b.dataset.guideMetric=metric.key;return b;}
function registerMetrics(scope,definitions){registry[scope]=Array.isArray(definitions)?definitions:Object.entries(definitions).map(([code,m])=>({...m,code}));}
function metricFrom(anchor){if(anchor.__analyticsMetric)return anchor.__analyticsMetric;const key=anchor.closest("[data-column-key]")?.dataset.columnKey;const help=anchor.dataset.help;return registry[domain()].find(m=>key&&m.key===key||help&&m.help===help);}
function ensureDialog(){if(dialog)return dialog;dialog=node("dialog",null,"analytics-guide-dialog");dialog.id="analyticsGuideDialog";dialog.setAttribute("aria-labelledby","analyticsGuideTitle");dialog.setAttribute("aria-describedby","analyticsGuideIntro");document.body.append(dialog);
 dialog.addEventListener("click",event=>{if(event.target===dialog){const r=dialog.getBoundingClientRect();if(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom)dialog.close();}});
 dialog.addEventListener("close",()=>{let target=opener;opener=null;if(!target?.isConnected||target.disabled||target.closest("[inert]")){const key=target?.dataset.guideMetric;target=key?document.querySelector('[data-guide-metric="'+CSS.escape(key)+'"]'):null;if(!target)target=element(domain()==="as"?"asToolsToggle":"analyticsToolsToggle");}target?.focus({preventScroll:true});});return dialog;}
function open(topic,anchor,metric,legacy){const d=ensureDialog();if(!d.open)opener=anchor||document.activeElement;
 let data=TOPICS[topic]||TOPICS.basics;
 if(domain()==="as"){
  if(topic==="basics")data={...data,example:"“슬라이드장 댐퍼 불량 접수가 늘었나?” → 대분류 슬라이드장 + 사유 댐퍼 불량 + 월별 추이 + AS 신청건수. 처리 대기가 궁금하면 미완료건수도 함께 선택합니다.",related:["as-basis","as-reason","as-payment","metrics"]};
  if(topic==="metrics")data={...data,example:"AS 신청건수 + 미완료건수 + AS 비용을 함께 선택하면 접수량, 아직 처리되지 않은 건, 저장 비용의 규모를 비교할 수 있습니다.",tips:["건수와 원화 금액은 단위별 독립 축을 읽습니다. 선 높이가 비슷해도 같은 크기나 비율을 뜻하지 않습니다.","AS 비용과 수납완료·미수납 비용은 포함 범위가 겹칠 수 있습니다. 화면에 함께 있다고 모두 더하지 않습니다.","표에서 지표를 삭제하면 그래프에서도 빠집니다. 표는 여러 지표를 둘 수 있고 그래프는 최대 "+limit()+"개입니다."],related:["as-basis","as-payment","units"]};
  if(topic==="period")data={...data,example:"11월 신청 AS가 12월에 완료되면, 다시 조회한 11월 신청의 완료건수에는 반영됩니다. 이것을 12월 완료일 기준 처리 실적으로 해석하지 않습니다.",related:["as-basis","trend","as-insights"]};
  if(topic==="details")data={...data,intro:"표의 상세보기를 누르면 해당 업체·대분류·사유·기간에 포함된 실제 AS 신청을 확인합니다.",tips:["선택 사유와 저장된 원문 제목을 함께 확인해 분류 기준을 알 수 있습니다.","신청별 비용·처리·수납 상태를 보고 집계에 포함된 이유를 확인합니다.","상세의 합계는 선택한 행 전체이고 페이지를 바꾸어도 그대로입니다."],related:["as-basis","as-payment","exports"]};
 }

 if(topic==="metric"&&metric){const m=registry[metric.domain||domain()].find(x=>x.code&&x.code===metric.code||x.key&&x.key===metric.key)||metric;const examples=METRIC_EXAMPLES[m.key];data={title:m.label+(m.unit?" ("+m.unit+")":""),intro:m.help||"선택한 대상의 해당 숫자를 집계합니다.",example:examples?.[0]||"표에 추가하면 업체·제품·사유 등의 행마다 이 지표를 비교할 수 있습니다. 그래프에서도 선택해 흐름과 차이를 볼 수 있습니다.",tips:[examples?.[1]||"다른 단위와 비교할 때는 각 축의 단위를 확인해 주세요.",(domain()==="sales"&&element("analyticsDeliveryView")?.value==="COMPOSITION"?"현재 배송수단 구성 보기에서는 기준 지표 1개를 배송수단 색상별로 비교합니다. 여러 지표를 함께 보려면 기존 업체·제품 비교 또는 배송수단별 합계로 바꾸세요.":"표에서 항목을 삭제하면 그래프에서도 빠집니다. 그래프는 최대 "+limit()+"개를 선택할 수 있습니다.")],related:(metric.domain||domain())==="as"?["as-basis","as-handlers","as-payment","details"]:["taskGroupCount","deliveryCount","deliveryDoneCount","deliveryPendingCount","nonDeliveryCount","directDeliveryCount","siteDeliveryCount","siteOrderCount","siteUnresolvedOrderCount"].includes(m.key)?["shipping-sites","shipping-handlers","details"]:["sales-basis","sales-types","units"]};}
 if(topic==="legacy")data={title:"이 항목은 어떻게 사용하나요?",intro:legacy,example:"조건·지표를 추가한 뒤 조회하면 그 범위의 결과를 확인할 수 있습니다. 숫자의 포함 범위가 궁금하면 지표 옆 도움말을 확인해 주세요.",related:["rows","metrics",domain()==="as"?"as-basis":"sales-basis"]};
 d.replaceChildren();const header=node("header",null,"analytics-guide-header"),title=node("h2",data.title);title.id="analyticsGuideTitle";title.tabIndex=-1;const close=node("button","×","analytics-guide-close");close.type="button";close.setAttribute("aria-label","도움말 닫기");close.onclick=()=>d.close();header.append(title,close);d.append(header);
 const body=node("div",null,"analytics-guide-body"),intro=node("p",data.intro,"analytics-guide-intro");intro.id="analyticsGuideIntro";body.append(intro);
 if(data.steps?.length){body.append(node("h3","이렇게 설정해 보세요"));const list=node("ol");data.steps.forEach(text=>list.append(node("li",text)));body.append(list);}
 if(data.example){const example=node("section",null,"analytics-guide-example");example.append(node("h3","업무에서 보는 예"),node("p",data.example));body.append(example);}
 if(data.tips?.length){body.append(node("h3","숫자를 읽을 때 확인할 점"));const list=node("ul");data.tips.forEach(text=>list.append(node("li",text)));body.append(list);}
 if(data.related?.length){const related=node("nav",null,"analytics-guide-related");related.setAttribute("aria-label","관련 도움말");related.append(node("h3","함께 보면 좋은 설명"));for(const key of data.related){const b=node("button",TOPICS[key].title);b.type="button";b.onclick=()=>open(key,b);related.append(b);}body.append(related);}
 d.append(body);const footer=node("footer",null,"analytics-guide-footer"),done=node("button","확인","btn btn-primary");done.type="button";done.onclick=()=>d.close();footer.append(node("small","도움말을 열어도 조회 조건과 선택 항목은 바뀌지 않습니다."),done);d.append(footer);if(!d.open)d.showModal();title.focus({preventScroll:true});}



const fieldTopics={
 analyticsDeliveryHandler:"shipping-handlers",asHandler:"as-handlers",asDetailKind:"as-handlers",analyticsChartType:"chart-type",analyticsChartMetric:"chart-range",analyticsChartLimit:"chart-range",analyticsChartSortDir:"sort",analyticsTimeGrouping:"trend",analyticsKeyword:"search",analyticsDeliveryView:"shipping-sites",analyticsDeliveryMethod:"shipping-filter",fromDate:"period",toDate:"period",analyticsSortKey:"sort",analyticsSortDir:"sort",analyticsPageSize:"sort",
 asFrom:"period",asTo:"period",asCompany:"search",asCategory:"as-reason",asReason:"as-reason",asCharge:"as-payment",asPayment:"as-payment",asPrimary:"rows",asTime:"trend",asDimensionSelect:"as-dimensions",asChartType:"chart-type",asChartLimit:"chart-range",asSortKey:"sort",asSortDir:"sort",asPageSize:"sort",
 analyticsDetailKind:"details",analyticsDetailDay:"period",analyticsDetailSort:"sort",analyticsDetailKeyword:"search"
};
function enhance(){
 for(const [id,topic]of Object.entries(fieldTopics)){const control=element(id);if(!control||control.dataset.guideAttached)continue;const label=control.closest("label");if(!label)continue;
  const wrapper=node("div",null,"analytics-help-field");if(label.classList.contains("analytics-search")||label.classList.contains("as-full"))wrapper.classList.add("analytics-help-field-wide");
  label.before(wrapper);wrapper.append(label,button(topic));control.dataset.guideAttached="true";label.classList.add("analytics-help-label");
  const caption=node("span",null,"analytics-help-caption");const textNodes=[...label.childNodes].filter(n=>n.nodeType===Node.TEXT_NODE&&n.textContent.trim());for(const textNode of textNodes)caption.append(textNode);if(caption.childNodes.length)label.prepend(caption);
 }
 for(const q of document.querySelectorAll(".help-q")){q.tabIndex=0;q.setAttribute("role","button");q.setAttribute("aria-haspopup","dialog");q.setAttribute("aria-label","항목 설명 열기");}
 const placements=[["#analyticsChartCompare","metrics"],["#asChartMetrics","metrics"],["#asMetrics","metrics"],["#asDimensionBox","as-dimensions"],[".analytics-kind-filters","sales-types"],[".as-insights-detail > summary","as-insights"],["#asDetailsTitle","details"],["#analyticsDeliveryPreset","shipping-counts"],["#asHandlerPreset","as-handlers"]];
 for(const [selector,topic]of placements){const target=document.querySelector(selector);if(!target||target.dataset.guideHeading)continue;if(target.matches("summary,h1,h2,h3,legend"))target.append(button(topic));else if(target.previousElementSibling?.tagName==="LEGEND")target.previousElementSibling.append(button(topic));else{const heading=node("div",null,"analytics-guide-section-heading");heading.append(node("span","선택 방법"),button(topic));target.before(heading);}target.dataset.guideHeading="true";}
 for(const card of document.querySelectorAll("[data-revenue-key]")){if(card.dataset.guideAttached)continue;const metric=registry.sales.find(m=>m.key===card.dataset.revenueKey);if(metric){card.append(metricButton(metric,"sales"));card.dataset.guideAttached="true";}}
 const tabs=document.querySelector(".analytics-result-tabs");if(tabs&&!element("analyticsGuideWelcome")){const welcome=node("div",null,"analytics-guide-welcome");welcome.id="analyticsGuideWelcome";const b=node("button","분석 화면 읽는 법 · 처음 시작하기");b.type="button";b.dataset.analyticsHelp="basics";b.setAttribute("aria-haspopup","dialog");welcome.append(node("span","필요한 숫자부터 차근차근 살펴보세요."),b);tabs.before(welcome);}
}
document.addEventListener("click",event=>{const target=event.target.closest?.("[data-analytics-help],.help-q");if(!target)return;event.preventDefault();event.stopImmediatePropagation();const metric=metricFrom(target);open(metric?"metric":target.dataset.analyticsHelp||"legacy",target,metric,target.dataset.help||"");},true);
document.addEventListener("keydown",event=>{if(dialog?.open&&event.key==="Escape"){event.stopImmediatePropagation();return;}const q=event.target.closest?.(".help-q");if(q&&(event.key==="Enter"||event.key===" ")){event.preventDefault();event.stopImmediatePropagation();const metric=metricFrom(q);open(metric?"metric":q.dataset.analyticsHelp||"legacy",q,metric,q.dataset.help||"");}},true);
global.AnalyticsGuide={limit,button,metricButton,registerMetrics,enhance,open,isOpen:()=>!!dialog?.open};
document.addEventListener("DOMContentLoaded",enhance);
})(window);
