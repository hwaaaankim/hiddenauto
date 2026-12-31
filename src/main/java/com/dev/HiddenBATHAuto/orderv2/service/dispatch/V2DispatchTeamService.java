package com.dev.HiddenBATHAuto.orderv2.service.dispatch;

import com.dev.HiddenBATHAuto.orderv2.service.dispatch.V2DispatchDeliveryAddressPolicy.AddressInput;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.DirectDeliveryPreviewRow;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.RegionHandlerMatchRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.RegionHandlerMatchResponse;
import com.dev.HiddenBATHAuto.orderv2.service.productOrderAdd.V2DeliveryHandlerAutoAssignService;
import com.dev.HiddenBATHAuto.orderv2.utils.V2CompanyDefaultDeliveryAddress;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dev.HiddenBATHAuto.orderv2.dto.orderchange.OrderFieldChangeCommand;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkDeliveryMethodChangeRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkDeliveryMethodChangeResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkDeliveryMethodPreviewResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkHandlerChangeRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkHandlerChangeResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkHandlerChangePreviewResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkOrderInfoDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.DeliveryMethodOptionDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.OrderHandlerAssignmentDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.OrderManagementItemDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.OrderManagementSaveRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.OrderManagementSaveResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.BulkDispatchCompleteResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.BulkDispatchFailDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DeliveryMethodDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderRowDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderSearchRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderSearchResponse;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderChangeSourceArea;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderWorkArea;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.auth.TeamCategory;
import com.dev.HiddenBATHAuto.orderv2.model.caculate.DeliveryMethod;
import com.dev.HiddenBATHAuto.orderv2.model.task.DeliveryOrderIndex;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderItem;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2MemberRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.caculate.V2DeliveryMethodRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2DeliveryOrderIndexRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryMethodAssignmentPolicy;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryMethodAssignmentPolicy.MethodGroup;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryOrderIndexService;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderOperationalChangeRecorder;
import com.dev.HiddenBATHAuto.orderv2.utils.DeliveryAddressNormalizationUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
public class V2DispatchTeamService {
    private final com.dev.HiddenBATHAuto.orderv2.V2Storage queueStorage;
    private final com.dev.HiddenBATHAuto.orderv2.V2ProductionText productionText;
    private final com.dev.HiddenBATHAuto.orderv2.V2Billing billing;

    private static final int DEFAULT_SIZE = 50;
    private static final int MAX_SIZE = 100;

    private static final String DISPATCH_TEAM_NAME = "출고팀";
    private static final String DELIVERY_TEAM_NAME = "배송팀";
    private static final Long PRODUCTION_TEAM_ID = 2L;
    private static final Set<String> DISPATCH_PRODUCT_CATEGORY_NAMES = Set.of(
            "슬라이드장",
            "상부장",
            "하부장",
            "플랩장",
            "거울",
            "LED거울",
            "욕실용품"
    );
    private static final Set<OrderStatus> DISPATCH_SEARCHABLE_STATUSES = Set.of(
            OrderStatus.CONFIRMED,
            OrderStatus.PRODUCTION_DONE,
            OrderStatus.DISPATCH_DONE
    );
    private static final Set<String> LOCAL_VISIT_COMPANY_BUSINESS_NUMBERS = Set.of(
            "3050928148",
            "7662900213"
    );

    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @jakarta.persistence.PersistenceContext(unitName="orderV2") private EntityManager entityManager;
    private final ObjectMapper objectMapper;

    private final V2OrderRepository orderRepository;
    private final V2DeliveryMethodRepository deliveryMethodRepository;
    private final V2MemberRepository memberRepository;
    private final V2DeliveryOrderIndexRepository deliveryOrderIndexRepository;
    private final V2DeliveryOrderIndexService deliveryOrderIndexService;
    private final V2OrderOperationalChangeRecorder changeRecorder;
    private final V2DeliveryHandlerAutoAssignService deliveryHandlerAutoAssignService;

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public DispatchOrderSearchResponse searchDispatchOrders(
            DispatchOrderSearchRequest request,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        DispatchOrderSearchRequest normalizedRequest = normalizeSearchRequest(request);
        int size = normalizeSize(normalizedRequest.getSize());

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Order> cq = cb.createQuery(Order.class);
        Root<Order> orderRoot = cq.from(Order.class);

        Join<Order, Task> taskJoin = orderRoot.join("task", JoinType.LEFT);
        Join<Task, Member> requestedByJoin = taskJoin.join("requestedBy", JoinType.LEFT);
        Join<Member, Company> companyJoin = requestedByJoin.join("company", JoinType.LEFT);
        Join<Order, TeamCategory> categoryJoin = orderRoot.join("productCategory", JoinType.LEFT);
        Join<Order, DeliveryMethod> deliveryMethodJoin = orderRoot.join("deliveryMethod", JoinType.LEFT);
        Join<Order, OrderItem> orderItemJoin = orderRoot.join("orderItem", JoinType.LEFT);

        List<Predicate> predicates = new ArrayList<>();

        addCommonSearchPredicates(
                cb,
                predicates,
                orderRoot,
                requestedByJoin,
                companyJoin,
                categoryJoin,
                deliveryMethodJoin,
                orderItemJoin,
                normalizedRequest
        );

        List<Long> loadedOrderIds = normalizeIds(normalizedRequest.getLoadedOrderIds());
        if (!loadedOrderIds.isEmpty()) {
            predicates.add(cb.not(orderRoot.get("id").in(loadedOrderIds)));
        }

        Predicate cursorPredicate = buildCursorPredicate(
                cb,
                orderRoot,
                normalizedRequest.getLastStatusSort(),
                normalizedRequest.getLastOrderId()
        );

        if (cursorPredicate != null) {
            predicates.add(cursorPredicate);
        }

        Expression<Integer> statusSort = buildStatusSortExpression(cb, orderRoot);

        cq.select(orderRoot)
                .where(predicates.toArray(new Predicate[0]))
                .orderBy(
                        cb.asc(statusSort),
                        cb.desc(orderRoot.get("id"))
                );

        TypedQuery<Order> query = entityManager.createQuery(cq);
        query.setMaxResults(size + 1);

        List<Order> fetchedOrders = query.getResultList();

        boolean hasNext = fetchedOrders.size() > size;
        List<Order> visibleOrders = hasNext
                ? fetchedOrders.subList(0, size)
                : fetchedOrders;

        productionText.load(visibleOrders);
        List<DispatchOrderRowDto> rows = visibleOrders.stream()
                .map(this::toDispatchOrderRowDto)
                .toList();

        Integer nextLastStatusSort = null;
        Long nextLastOrderId = null;

        if (!rows.isEmpty()) {
            DispatchOrderRowDto lastRow = rows.get(rows.size() - 1);
            nextLastStatusSort = lastRow.getStatusSort();
            nextLastOrderId = lastRow.getOrderId();
        }

        return DispatchOrderSearchResponse.builder()
                .orders(rows)
                .hasNext(hasNext)
                .nextLastStatusSort(nextLastStatusSort)
                .nextLastOrderId(nextLastOrderId)
                .requestedSize(size)
                .returnedSize(rows.size())
                .build();
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public byte[] createDispatchOrdersExcel(
            DispatchOrderSearchRequest request,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        DispatchOrderSearchRequest normalizedRequest = normalizeSearchRequest(request);
        List<Order> orders = findDispatchOrdersForExcel(normalizedRequest);
        productionText.load(orders);

        List<DispatchOrderRowDto> rows = orders.stream()
                .map(this::toDispatchOrderRowDto)
                .toList();

        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("출고팀 업무현황");

            configurePrint(sheet);
            createExcelSheet(workbook, sheet, rows, normalizedRequest);

            workbook.write(out);
            return out.toByteArray();

        } catch (IOException e) {
            throw new IllegalStateException("엑셀 파일 생성 중 오류가 발생했습니다.", e);
        }
    }

    @Transactional("v2Tx")
    public BulkDispatchCompleteResponse completeDispatchOrders(
            List<Long> orderIds,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        List<Long> normalizedIds = normalizeIds(orderIds);

        if (normalizedIds.isEmpty()) {
            return BulkDispatchCompleteResponse.builder()
                    .requestedCount(0)
                    .updatedCount(0)
                    .failedCount(0)
                    .build();
        }

        List<Order> foundOrders = orderRepository.findAllById(normalizedIds);
        Map<Long, Order> orderMap = new LinkedHashMap<>();

        for (Order order : foundOrders) {
            if (order != null && order.getId() != null) {
                orderMap.put(order.getId(), order);
            }
        }

        List<Long> updatedOrderIds = new ArrayList<>();
        List<DispatchOrderRowDto> updatedRows = new ArrayList<>();
        List<BulkDispatchFailDto> failedItems = new ArrayList<>();
        List<Order> saveTargets = new ArrayList<>();
        Map<Long, OrderStatus> beforeStatusMap = new LinkedHashMap<>();

        for (Long orderId : normalizedIds) {
            Order order = orderMap.get(orderId);

            if (order == null) {
                failedItems.add(BulkDispatchFailDto.builder()
                        .orderId(orderId)
                        .message("주문을 찾을 수 없습니다.")
                        .build());
                continue;
            }

            if (!isDispatchCompletableStatus(order.getStatus())) {
                failedItems.add(BulkDispatchFailDto.builder()
                        .orderId(orderId)
                        .message("생산완료 상태만 출고완료 처리할 수 있습니다.")
                        .build());
                continue;
            }

            beforeStatusMap.put(orderId, order.getStatus());
            billing.complete(order,OrderStatus.DISPATCH_DONE);
                order.setStatus(OrderStatus.DISPATCH_DONE);
            order.setUpdatedAt(LocalDateTime.now());

            saveTargets.add(order);
            updatedOrderIds.add(orderId);
        }

        if (!saveTargets.isEmpty()) {
            orderRepository.saveAll(saveTargets);
            orderRepository.flush();

            for (Order order : saveTargets) {
                changeRecorder.recordStatusChange(
                        order,
                        OrderChangeSourceArea.DISPATCH,
                        loginMember,
                        beforeStatusMap.get(order.getId()),
                        OrderStatus.DISPATCH_DONE,
                        "DISPATCH_COMPLETE",
                        "출고완료 처리",
                        "/team/v2/dispatchList/api/orders/complete",
                        OrderWorkArea.DISPATCH,
                        OrderWorkArea.DELIVERY
                );
                updatedRows.add(toDispatchOrderRowDto(order));
            }
        }

        return BulkDispatchCompleteResponse.builder()
                .updatedOrderIds(updatedOrderIds)
                .updatedRows(updatedRows)
                .failedItems(failedItems)
                .requestedCount(normalizedIds.size())
                .updatedCount(updatedOrderIds.size())
                .failedCount(failedItems.size())
                .build();
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public List<DispatchOrderRowDto> getOrderManagementPreview(
            List<Long> orderIds,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);
        return orderManagementPreview(orderIds, false);
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public List<DispatchOrderRowDto> getAdminOrderManagementPreview(List<Long> orderIds, Member actor) {
        validateAdmin(actor);
        return orderManagementPreview(orderIds, true);
    }

    /** Read-only proposals: apply and save never re-randomize the reviewed handler. */
    @Transactional(transactionManager="v2Tx", readOnly = true)
    public List<DirectDeliveryPreviewRow> getAdminDirectDeliveryPreview(
            List<Long> orderIds, LocalDate preferredDeliveryDate, Member actor) {
        validateAdmin(actor);
        List<DispatchOrderRowDto> selected = orderManagementPreview(orderIds, true);
        List<DeliveryMethod> directMethods = deliveryMethodRepository.findAll().stream()
                .filter(m -> V2DeliveryMethodAssignmentPolicy.containsKeyword(m.getMethodName(), "직배송")
                        && !isSiteDeliveryMethod(m) && V2DeliveryMethodAssignmentPolicy.allowsHandler(m)).toList();
        if (directMethods.size() != 1)
            throw new IllegalArgumentException("직배송 배송수단이 없거나 여러 개입니다. 배송수단 설정을 확인해 주세요.");
        DeliveryMethod direct = directMethods.get(0);
        Map<Long, Order> orders = findOrderMap(selected.stream().map(DispatchOrderRowDto::getOrderId).toList());
        Map<Long, Optional<Member>> companyHandlers = new HashMap<>();
        List<DirectDeliveryPreviewRow> result = new ArrayList<>();
        for (DispatchOrderRowDto selectedRow : selected) {
            Order order = orders.get(selectedRow.getOrderId());
            var row = new DirectDeliveryPreviewRow();
            row.setOrderId(order.getId());
            row.setDeliveryMethodId(direct.getId());
            Company company = order.getTask() == null || order.getTask().getRequestedBy() == null
                    ? null : order.getTask().getRequestedBy().getCompany();
            if (company == null) {
                row.setMessage("발주 업체를 찾을 수 없습니다. 업체 정보를 확인해 주세요.");
                result.add(row);
                continue;
            }
            row.setCompanyName(company.getCompanyName());
            var address = V2CompanyDefaultDeliveryAddress.from(company);
            row.setZipCode(address.zipCode()); row.setDoName(address.doName());
            row.setSiName(address.siName()); row.setGuName(address.guName());
            row.setRoadAddress(address.roadAddress()); row.setDetailAddress(address.detailAddress());
            row.setJibunAddress(company.getJibunAddress());
            List<String> notes = new ArrayList<>();
            row.setApplicable(new AddressInput(address.zipCode(), address.doName(), address.siName(),
                    address.guName(), address.roadAddress(), address.detailAddress()).hasDaumAddress());
            if (!row.isApplicable()) notes.add("업체 기본 주소의 우편번호 또는 도로명주소가 없습니다. 업체 주소를 보완한 뒤 다시 조회해 주세요.");
            if (address.fallbackUsed()) notes.add("엑셀 등록과 동일하게 업체 원본주소/지번주소를 기본 배송지로 사용합니다.");
            if (deliveryOrderIndexService.isDeliveryAssignmentAllowedStatus(order.getStatus())) {
                Member handler = companyHandlers.computeIfAbsent(company.getId(), id ->
                        deliveryHandlerAutoAssignService.findRandomDeliveryHandler(cleanInput(address.doName()),
                                cleanInput(address.siName()), cleanInput(address.guName()))).orElse(null);
                if (handler != null) {
                    row.setDeliveryHandlerId(handler.getId());
                    row.setDeliveryHandlerName(memberLabel(handler));
                } else notes.add("업체 행정구역에 일치하는 배송담당자가 없습니다. 적용 후 담당자를 직접 선택해야 저장할 수 있습니다.");
                if (preferredDeliveryDate == null && order.getPreferredDeliveryDate() == null) notes.add("출고일을 입력해야 저장할 수 있습니다.");
            } else notes.add("승인 전·취소 상태는 기존 정책에 따라 담당자를 배정하지 않습니다.");
            row.setMessage(String.join(" ", notes));
            result.add(row);
        }
        return result;
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public RegionHandlerMatchResponse findAdminRegionHandler(RegionHandlerMatchRequest request, Member actor) {
        validateAdmin(actor);
        if (request == null || request.getDeliveryMethodId() == null)
            throw new IllegalArgumentException("배송수단을 먼저 선택해 주세요.");
        DeliveryMethod method = deliveryMethodRepository.findById(request.getDeliveryMethodId())
                .orElseThrow(() -> new IllegalArgumentException("배송수단을 찾을 수 없습니다."));
        if (!V2DeliveryMethodAssignmentPolicy.allowsHandler(method))
            throw new IllegalArgumentException("선택한 배송수단에는 담당자를 배정하지 않습니다.");
        if (cleanInput(request.getZipCode()) == null || cleanInput(request.getRoadAddress()) == null
                || cleanInput(request.getDoName()) == null)
            throw new IllegalArgumentException("공통 주소를 먼저 검색해 주세요. 우편번호·주소·시도 정보가 필요합니다.");
        Member handler = deliveryHandlerAutoAssignService.findRandomDeliveryHandler(
                cleanInput(request.getDoName()), cleanInput(request.getSiName()), cleanInput(request.getGuName())).orElse(null);
        if (handler == null)
            return new RegionHandlerMatchResponse(null, "", "검색한 주소의 행정구역에 배정된 담당자가 없습니다. 담당자를 직접 선택해 주세요.");
        return new RegionHandlerMatchResponse(handler.getId(), memberLabel(handler),
                "행정구역 기준 담당자를 선택했습니다. 아래 적용 버튼을 눌러 발주에 반영해 주세요.");
    }

    private void validateAdmin(Member actor) {
        if (actor == null || actor.getRole() != com.dev.HiddenBATHAuto.orderv2.model.auth.MemberRole.ADMIN)
            throw new AccessDeniedException("관리자만 접근할 수 있습니다.");
    }

    private List<DispatchOrderRowDto> orderManagementPreview(List<Long> orderIds, boolean admin) {
        List<Long> normalizedIds = normalizeIds(orderIds);
        if (normalizedIds.isEmpty() || normalizedIds.size() > 500)
            throw new IllegalArgumentException("발주관리할 주문을 1~500건 선택해 주세요.");

        Map<Long, Order> orderMap = findOrderMap(normalizedIds);
        List<DispatchOrderRowDto> rows = new ArrayList<>();
        for (Long orderId : normalizedIds) {
            Order order = orderMap.get(orderId);
            if (order == null) {
                throw new IllegalArgumentException("주문을 찾을 수 없습니다. orderId=" + orderId);
            }
            if (!admin) validateBulkTargetOrder(order);
            rows.add(toDispatchOrderRowDto(order));
        }
        return rows;
    }

    /**
     * 통합 발주관리 저장입니다.
     *
     * <p>선택 주문, 배송수단, 담당자, 주소, 출고완료 가능 여부를 모두 검증한 다음에만
     * 엔티티를 변경합니다. 중간 검증 실패 시 어떤 주문도 변경되지 않습니다.</p>
     */
    @Transactional("v2Tx")
    public OrderManagementSaveResponse saveOrderManagement(
            OrderManagementSaveRequest request,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);
        return saveOrderManagementInternal(request, loginMember, false);
    }

    @Transactional("v2Tx")
    public OrderManagementSaveResponse saveAdminOrderManagement(OrderManagementSaveRequest request, Member actor) {
        validateAdmin(actor);
        return saveOrderManagementInternal(request, actor, true);
    }

    private OrderManagementSaveResponse saveOrderManagementInternal(
            OrderManagementSaveRequest request, Member loginMember, boolean admin) {
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new IllegalArgumentException("저장할 발주관리 내용이 없습니다.");
        }

        if (request.getItems().size() > 500) throw new IllegalArgumentException("한 번에 최대 500건까지 변경할 수 있습니다.");
        LinkedHashMap<Long, OrderManagementItemDto> requestedByOrderId = new LinkedHashMap<>();
        for (OrderManagementItemDto item : request.getItems()) {
            if (item == null || item.getOrderId() == null || item.getOrderId() <= 0) {
                throw new IllegalArgumentException("올바르지 않은 주문 ID가 포함되어 있습니다.");
            }
            if (requestedByOrderId.putIfAbsent(item.getOrderId(), item) != null) {
                throw new IllegalArgumentException("동일한 주문이 중복 포함되어 있습니다. orderId=" + item.getOrderId());
            }
        }

        List<Long> orderIds = new ArrayList<>(requestedByOrderId.keySet());
        billing.preflight(orderIds);
        Map<Long, Order> orderMap = findLockedOrderMap(orderIds);
        Map<Long, DeliveryMethod> methodCache = new HashMap<>();
        Map<Long, Member> handlerCache = new HashMap<>();
        Set<Long> handlerIdsToLock = new HashSet<>();
        List<OrderManagementPlan> plans = new ArrayList<>();

        for (Map.Entry<Long, OrderManagementItemDto> entry : requestedByOrderId.entrySet()) {
            Long orderId = entry.getKey();
            OrderManagementItemDto item = entry.getValue();
            Order order = orderMap.get(orderId);
            if (order == null) {
                throw new IllegalArgumentException("주문을 찾을 수 없습니다. orderId=" + orderId);
            }
            if (!admin) validateBulkTargetOrder(order);
            if (admin && !java.util.Objects.equals(item.getExpectedUpdatedAt(), String.valueOf(order.getUpdatedAt())))
                throw new IllegalStateException("다른 화면에서 변경된 발주입니다. 일괄변경 창을 다시 열어 최신 내용을 확인해 주세요. orderId=" + orderId);
            if (admin && item.isDispatchComplete()) throw new IllegalArgumentException("관리자 일괄변경에서는 상태를 변경할 수 없습니다.");
            if (!admin && item.getAdminMemo() != null) throw new IllegalArgumentException("비고 일괄변경은 관리자 기능입니다.");
            if (!admin && item.getPreferredDeliveryDate() != null) throw new IllegalArgumentException("출고일 일괄변경은 관리자 기능입니다.");

            if (item.getDeliveryMethodId() == null) {
                throw new IllegalArgumentException("배송수단을 선택해 주세요. orderId=" + orderId);
            }
            DeliveryMethod targetMethod = methodCache.computeIfAbsent(
                    item.getDeliveryMethodId(),
                    methodId -> deliveryMethodRepository.findById(methodId)
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "배송수단을 찾을 수 없습니다. orderId=" + orderId
                            ))
            );

            DeliveryOrderIndex existingIndex = findDeliveryOrderIndex(order);
            Member beforeHandler = resolveAssignedDeliveryHandler(order, existingIndex);
            if (beforeHandler != null && beforeHandler.getId() != null) {
                handlerIdsToLock.add(beforeHandler.getId());
            }

            boolean handlerRequired = V2DeliveryMethodAssignmentPolicy.requiresHandler(targetMethod)
                    && (!admin || deliveryOrderIndexService.isDeliveryAssignmentAllowedStatus(order.getStatus()));
            boolean optionalHandlerSelected = admin
                    && deliveryOrderIndexService.isDeliveryAssignmentAllowedStatus(order.getStatus())
                    && V2DeliveryMethodAssignmentPolicy.allowsHandler(targetMethod)
                    && item.getDeliveryHandlerId() != null;
            Member targetHandler = null;
            if (handlerRequired || optionalHandlerSelected) {
                targetHandler = getValidatedDeliveryHandler(item.getDeliveryHandlerId(), handlerCache);
                if (item.getPreferredDeliveryDate() == null) requireDeliveryDate(order);
                handlerIdsToLock.add(targetHandler.getId());
            }

            boolean siteDelivery = isSiteDeliveryMethod(targetMethod);
            AddressInput targetAddress = siteDelivery
                    ? normalizeSiteAddress(item)
                    : normalizeGeneralAddress(item);
            AddressInput persistedAddress = siteDelivery
                    ? persistedSiteAddress(order)
                    : persistedGeneralAddress(order);

            targetAddress = V2DispatchDeliveryAddressPolicy.resolveRequest(
                    targetAddress, persistedAddress, persistedActualAddress(order),
                    isSiteDeliveryMethod(order.getDeliveryMethod()) != siteDelivery,
                    siteDelivery ? item.isSiteAddressSearched() : item.isGeneralAddressSearched(),
                    item.getKeepDeliveryAddress(), orderId);

            String targetOrdererName = cleanInput(item.getOrdererName());
            String targetOrdererPhone = cleanInput(item.getOrdererPhone());
            // Older admin clients can omit these fields. Empty strings explicitly clear
            // a general-delivery value; an omitted field keeps the persisted value.
            if (admin && !siteDelivery) {
                if (item.getOrdererName() == null) targetOrdererName = cleanInput(order.getOrdererName());
                if (item.getOrdererPhone() == null) targetOrdererPhone = cleanInput(order.getOrdererPhone());
            }
            if (admin && (targetOrdererName != null && targetOrdererName.codePointCount(0, targetOrdererName.length()) > 50
                    || targetOrdererPhone != null && targetOrdererPhone.codePointCount(0, targetOrdererPhone.length()) > 30)) {
                throw new IllegalArgumentException("주문자 이름은 50자, 연락처는 30자 이내로 입력해 주세요. orderId=" + orderId);
            }
            if (siteDelivery && (targetOrdererName == null || targetOrdererPhone == null)) {
                throw new IllegalArgumentException(
                        "현장배송 수령자 이름과 연락처를 모두 입력해 주세요. orderId=" + orderId
                );
            }

            int targetDeliveryCost = item.getDeliveryCost() == null ? 0 : item.getDeliveryCost();
            if (targetDeliveryCost < 0) {
                throw new IllegalArgumentException("배송비는 0원 이상이어야 합니다. orderId=" + orderId);
            }

            if (item.isDispatchComplete() && order.getStatus() != OrderStatus.PRODUCTION_DONE) {
                throw new IllegalArgumentException(
                        "출고완료는 생산완료 상태의 주문만 선택할 수 있습니다. orderId=" + orderId
                );
            }

            plans.add(new OrderManagementPlan(
                    order,
                    targetMethod,
                    targetHandler,
                    siteDelivery,
                    targetAddress,
                    targetOrdererName,
                    targetOrdererPhone,
                    admin && item.getAdminMemo() != null ? item.getAdminMemo() : order.getAdminMemo(),
                    order.getAdminMemo(),
                    targetDeliveryCost,
                    item.isDispatchComplete(),
                    deliveryMethodLabel(order.getDeliveryMethod()),
                    memberLabel(beforeHandler),
                    beforeHandler != null ? beforeHandler.getId() : null,
                    order.getActualDeliveryAddressDisplay(),
                    order.getDeliveryCost(),
                    cleanInput(order.getOrdererName()),
                    cleanInput(order.getOrdererPhone()),
                    order.getStatus(),
                    order.getPreferredDeliveryDate(),
                    item.getPreferredDeliveryDate() != null ? item.getPreferredDeliveryDate().atTime(order.getPreferredDeliveryDate() != null ? order.getPreferredDeliveryDate().toLocalTime() : java.time.LocalTime.MIDNIGHT) : order.getPreferredDeliveryDate()
            ));
        }

        // Old queue owners must be locked for cleanup even if no longer active.
        // Only the handlers receiving a new assignment must pass the active-team check.
        Set<Long> assignmentHandlerIds = plans.stream()
                .map(OrderManagementPlan::targetHandler)
                .filter(Objects::nonNull)
                .map(Member::getId)
                .collect(java.util.stream.Collectors.toSet());
        lockDeliveryHandlerIds(handlerIdsToLock, assignmentHandlerIds);

        var customerSearchBefore = new java.util.HashMap<Long, com.dev.HiddenBATHAuto.orderv2.model.task.audit.CustomerOrderSearchSnapshot>();
        for (OrderManagementPlan plan : plans) customerSearchBefore.put(plan.order().getId(),
            com.dev.HiddenBATHAuto.orderv2.model.task.audit.CustomerOrderSearchSnapshot.from(plan.order()));
        LocalDateTime now = LocalDateTime.now();
        for (OrderManagementPlan plan : plans) {
            Order order = plan.order();
            order.setPreferredDeliveryDate(plan.deliveryDate());
            billing.updateShipping(order,plan.targetMethod(),plan.deliveryCost(),loginMember.getId());
            order.setDeliveryMethod(plan.targetMethod());
            order.setAssignedDeliveryHandler(plan.targetHandler());
            order.setAssignedDeliveryTeam(plan.targetHandler() != null
                    ? plan.targetHandler().getTeamCategory()
                    : null);
            order.setDeliveryCost(plan.deliveryCost());
            if (admin) order.setAdminMemo(plan.adminMemo());

            if (plan.siteDelivery()) {
                applySiteAddress(order, plan.address());
            } else {
                applyGeneralAddress(order, plan.address());
                clearSiteAddress(order);
            }
            if (admin || plan.siteDelivery()) {
                order.setOrdererName(plan.ordererName());
                order.setOrdererPhone(plan.ordererPhone());
            }

            if (plan.dispatchComplete()) {
                billing.complete(order,OrderStatus.DISPATCH_DONE);
                order.setStatus(OrderStatus.DISPATCH_DONE);
            }
            order.setUpdatedAt(now);
            // Synchronize each order and its queue before mutating the next order.
            // If all Orders are changed first, old indexes of later orders become
            // invisible to queue normalization while still occupying unique slots.
            // A multi-order handler swap can then collide with those old slots.
            // All plans are already validated and all old/new owners locked above;
            // the surrounding transaction still rolls back the entire batch on failure.
            orderRepository.saveAndFlush(order);
            if (plan.targetHandler() == null) {
                deliveryOrderIndexService.removeIndex(order);
            } else {
                deliveryOrderIndexService.ensureIndex(order);
            }
        }
        List<Order> saveTargets = plans.stream().map(OrderManagementPlan::order).toList();
        deliveryOrderIndexRepository.flush();

        for (OrderManagementPlan plan : plans) {
            Order order = plan.order();
            String managementPath = admin ? "/admin/v2/order-management" : "/team/v2/dispatchList/api/orders/order-management";
            OrderChangeSourceArea source = admin ? OrderChangeSourceArea.MANAGEMENT : OrderChangeSourceArea.DISPATCH;
            OrderFieldChangeCommand methodChange = OrderFieldChangeCommand.of(
                    "deliveryMethod", "배송수단",
                    plan.beforeMethodLabel(), deliveryMethodLabel(plan.targetMethod()),
                    admin ? OrderWorkArea.PRODUCTION : null, OrderWorkArea.DISPATCH, OrderWorkArea.DELIVERY);
            OrderFieldChangeCommand handlerChange = OrderFieldChangeCommand.of(
                    "assignedDeliveryHandler", "배송담당자",
                    plan.beforeHandlerLabel(), memberLabel(plan.targetHandler()),
                    admin ? OrderWorkArea.PRODUCTION : null, OrderWorkArea.DISPATCH, OrderWorkArea.DELIVERY);

            if (methodChange.isActuallyChanged() || handlerChange.isActuallyChanged()) {
                boolean methodChanged = methodChange.isActuallyChanged();
                changeRecorder.recordChangesWithAdditionalRecipients(
                        order,
                        source,
                        loginMember,
                        methodChanged ? "DISPATCH_DELIVERY_METHOD_CHANGE" : "DISPATCH_HANDLER_CHANGE",
                        admin ? "관리자 배송수단/담당자 변경" : methodChanged ? "출고팀 배송수단/담당자 변경" : "출고팀 배송담당자 변경",
                        managementPath,
                        plan.beforeHandlerId() != null ? List.of(plan.beforeHandlerId()) : List.of(),
                        customerSearchBefore.get(order.getId()),
                        methodChange,
                        handlerChange
                );
            }

            List<OrderFieldChangeCommand> addressChanges = new ArrayList<>();
            if (admin) addressChanges.add(OrderFieldChangeCommand.of("adminMemo", "관리자 비고",
                    plan.beforeAdminMemo(), plan.adminMemo(), OrderWorkArea.PRODUCTION, OrderWorkArea.DISPATCH, OrderWorkArea.DELIVERY));
            addressChanges.add(OrderFieldChangeCommand.of(
                    "deliveryAddress", plan.siteDelivery() ? "현장주소" : "배송주소",
                    plan.beforeAddress(), plan.address().display(),
                    admin ? OrderWorkArea.PRODUCTION : null, OrderWorkArea.DISPATCH, OrderWorkArea.DELIVERY));
            if (admin || plan.siteDelivery()) {
                addressChanges.add(OrderFieldChangeCommand.of(
                        "ordererName", admin ? "주문자 이름" : "현장배송 수령자",
                        plan.beforeOrdererName(), plan.ordererName(),
                        admin ? OrderWorkArea.PRODUCTION : null, OrderWorkArea.DISPATCH, OrderWorkArea.DELIVERY));
                addressChanges.add(OrderFieldChangeCommand.of(
                        "ordererPhone", admin ? "주문자 연락처" : "현장배송 수령자 연락처",
                        plan.beforeOrdererPhone(), plan.ordererPhone(),
                        admin ? OrderWorkArea.PRODUCTION : null, OrderWorkArea.DISPATCH, OrderWorkArea.DELIVERY));
            }

            changeRecorder.recordChanges(
                    order,
                    source,
                    loginMember,
                    admin ? "MANAGEMENT_ORDER_UPDATE" : "DISPATCH_DELIVERY_ADDRESS_CHANGE",
                    admin ? "관리자 배송지·주문자·비고 변경" : "출고팀 배송지 정보 변경",
                    managementPath,
                    customerSearchBefore.get(order.getId()),
                    addressChanges.toArray(OrderFieldChangeCommand[]::new)
            );

            changeRecorder.recordChanges(
                    order,
                    source,
                    loginMember,
                    "DISPATCH_DELIVERY_COST_CHANGE",
                    admin ? "관리자 배송비 변경" : "출고팀 배송비 변경",
                    managementPath,
                    OrderFieldChangeCommand.of(
                            "deliveryCost", "배송비",
                            plan.beforeDeliveryCost(), plan.deliveryCost(),
                            OrderWorkArea.DISPATCH)
            );

            if (!java.util.Objects.equals(plan.beforeDeliveryDate(), plan.deliveryDate())) {
                changeRecorder.recordChanges(order, source, loginMember, "MANAGEMENT_DELIVERY_DATE_CHANGE",
                        "관리자 출고일 변경", managementPath, customerSearchBefore.get(order.getId()),
                        OrderFieldChangeCommand.of("preferredDeliveryDate", "출고일", plan.beforeDeliveryDate(), plan.deliveryDate(),
                                OrderWorkArea.PRODUCTION, OrderWorkArea.DISPATCH, OrderWorkArea.DELIVERY));
            }
            if (plan.dispatchComplete()) {
                changeRecorder.recordStatusChange(
                        order,
                        source,
                        loginMember,
                        plan.beforeStatus(),
                        OrderStatus.DISPATCH_DONE,
                        "DISPATCH_COMPLETE",
                        "출고완료 처리",
                        managementPath,
                        OrderWorkArea.DISPATCH,
                        OrderWorkArea.DELIVERY
                );
            }
        }

        List<DispatchOrderRowDto> updatedRows = saveTargets.stream()
                .map(this::toDispatchOrderRowDto)
                .toList();
        return OrderManagementSaveResponse.builder()
                .requestedCount(plans.size())
                .updatedCount(plans.size())
                .updatedOrderIds(saveTargets.stream().map(Order::getId).toList())
                .updatedRows(updatedRows)
                .build();
    }

    @Transactional("v2Tx")
    public DeliveryMethodDto updateDeliveryMethod(
            Long orderId,
            Long deliveryMethodId,
            Long deliveryHandlerId,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        if (orderId == null) {
            throw new IllegalArgumentException("주문 ID가 없습니다.");
        }

        if (deliveryMethodId == null) {
            throw new IllegalArgumentException("배송수단 ID가 없습니다.");
        }

        Order order = entityManager.find(
                Order.class,
                orderId,
                LockModeType.PESSIMISTIC_WRITE
        );

        if (order == null) {
            throw new IllegalArgumentException("주문을 찾을 수 없습니다.");
        }

        validateBulkTargetOrder(order);

        DeliveryMethod nextDeliveryMethod = deliveryMethodRepository.findById(deliveryMethodId)
                .orElseThrow(() -> new IllegalArgumentException("배송수단을 찾을 수 없습니다."));

        boolean nextHandlerRequired = V2DeliveryMethodAssignmentPolicy.requiresHandler(nextDeliveryMethod);
        DeliveryOrderIndex existingIndex = findDeliveryOrderIndex(order);
        Member currentHandler = resolveAssignedDeliveryHandler(order, existingIndex);
        String beforeMethodLabel = deliveryMethodLabel(order.getDeliveryMethod());
        String beforeHandlerLabel = memberLabel(currentHandler);
        Member nextHandler = null;
        Set<Long> affectedHandlerIds = new HashSet<>();

        if (currentHandler != null && currentHandler.getId() != null) {
            affectedHandlerIds.add(currentHandler.getId());
        }

        if (nextHandlerRequired) {
            Long resolvedHandlerId = deliveryHandlerId != null
                    ? deliveryHandlerId
                    : currentHandler != null ? currentHandler.getId() : null;

            if (resolvedHandlerId == null) {
                throw new IllegalArgumentException(
                        safeTextOrDash(nextDeliveryMethod.getMethodName())
                                + "으로 변경하려면 배송 담당자를 선택해야 합니다."
                );
            }

            nextHandler = getValidatedDeliveryHandler(resolvedHandlerId, new HashMap<>());
            requireDeliveryDate(order);
            affectedHandlerIds.add(nextHandler.getId());
        }

        lockDeliveryHandlerIds(affectedHandlerIds);

        var customerSearchBefore = com.dev.HiddenBATHAuto.orderv2.model.task.audit.CustomerOrderSearchSnapshot.from(order);
        retainAddressOnMethodChange(order, nextDeliveryMethod);
        billing.checkShipping(order,nextDeliveryMethod,order.getDeliveryCost());
            order.setDeliveryMethod(nextDeliveryMethod);
        order.setAssignedDeliveryHandler(nextHandler);
        order.setAssignedDeliveryTeam(nextHandler != null ? nextHandler.getTeamCategory() : null);
        order.setUpdatedAt(LocalDateTime.now());
        orderRepository.save(order);
        orderRepository.flush();

        if (!nextHandlerRequired) {
            deliveryOrderIndexService.removeIndex(order);
        } else {
            deliveryOrderIndexService.ensureIndex(order);
        }

        deliveryOrderIndexRepository.flush();

        changeRecorder.recordChangesWithAdditionalRecipients(
                order,
                OrderChangeSourceArea.DISPATCH,
                loginMember,
                "DISPATCH_DELIVERY_METHOD_CHANGE",
                "출고팀 배송수단/담당자 변경",
                "/team/v2/dispatchList/api/orders/" + orderId + "/delivery-method",
                currentHandler != null && currentHandler.getId() != null
                        ? List.of(currentHandler.getId())
                        : List.of(),
                customerSearchBefore,
                OrderFieldChangeCommand.of(
                        "deliveryMethod",
                        "배송수단",
                        beforeMethodLabel,
                        deliveryMethodLabel(nextDeliveryMethod),
                        OrderWorkArea.DISPATCH,
                        OrderWorkArea.DELIVERY
                ),
                OrderFieldChangeCommand.of(
                        "assignedDeliveryHandler",
                        "배송담당자",
                        beforeHandlerLabel,
                        memberLabel(nextHandler),
                        OrderWorkArea.DISPATCH,
                        OrderWorkArea.DELIVERY
                )
        );

        DeliveryOrderIndex savedDeliveryOrderIndex = findDeliveryOrderIndex(order);
        return toDeliveryMethodDto(nextDeliveryMethod, savedDeliveryOrderIndex);
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public BulkHandlerChangePreviewResponse previewBulkHandlerChange(
            List<Long> orderIds,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        List<Long> normalizedIds = normalizeIds(orderIds);

        if (normalizedIds.isEmpty()) {
            throw new IllegalArgumentException("담당자를 변경할 주문을 1건 이상 선택해 주세요.");
        }

        Map<Long, Order> orderMap = findOrderMap(normalizedIds);

        List<BulkOrderInfoDto> changeableOrders = new ArrayList<>();
        List<BulkOrderInfoDto> excludedOrders = new ArrayList<>();
        List<BulkOrderInfoDto> blockingOrders = new ArrayList<>();

        for (Long orderId : normalizedIds) {
            Order order = orderMap.get(orderId);

            if (order == null) {
                blockingOrders.add(missingBulkOrderInfo(orderId, "주문을 찾을 수 없습니다."));
                continue;
            }

            if (!isVisibleDispatchStatus(order.getStatus())) {
                blockingOrders.add(toBulkOrderInfo(order, "현재 상태에서는 출고팀 일괄 변경을 할 수 없습니다."));
                continue;
            }

            if (!V2DeliveryMethodAssignmentPolicy.requiresHandler(order.getDeliveryMethod())) {
                String methodName = deliveryMethodName(order);
                excludedOrders.add(toBulkOrderInfo(
                        order,
                        methodName + " 건은 담당자 지정이 불가능합니다. "
                                + "배송수단을 직배송/현장배송으로 변경한 후 담당자를 지정할 수 있습니다."
                ));
                continue;
            }

            if (order.getPreferredDeliveryDate() == null) {
                blockingOrders.add(toBulkOrderInfo(order, "배송희망일이 없어 담당자 배정 순번을 생성할 수 없습니다."));
                continue;
            }

            changeableOrders.add(toBulkOrderInfo(order, null));
        }

        return BulkHandlerChangePreviewResponse.builder()
                .requestedCount(normalizedIds.size())
                .changeableCount(changeableOrders.size())
                .excludedCount(excludedOrders.size())
                .blockingCount(blockingOrders.size())
                .exclusionConfirmationRequired(!excludedOrders.isEmpty())
                .changeableOrders(changeableOrders)
                .excludedOrders(excludedOrders)
                .blockingOrders(blockingOrders)
                .build();
    }

    @Transactional("v2Tx")
    public BulkHandlerChangeResponse bulkChangeDeliveryHandler(
            BulkHandlerChangeRequest request,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        if (request == null) {
            throw new IllegalArgumentException("일괄 담당자 변경 요청이 없습니다.");
        }

        List<Long> normalizedIds = normalizeIds(request.getOrderIds());

        if (normalizedIds.isEmpty()) {
            throw new IllegalArgumentException("담당자를 변경할 주문을 1건 이상 선택해 주세요.");
        }

        Member targetHandler = getValidatedDeliveryHandler(
                request.getDeliveryHandlerId(),
                new HashMap<>()
        );

        Map<Long, Order> orderMap = findLockedOrderMap(normalizedIds);
        List<Order> changeTargets = new ArrayList<>();
        Map<Long, String> beforeHandlerLabels = new LinkedHashMap<>();
        Map<Long, Long> beforeHandlerIds = new LinkedHashMap<>();
        List<Long> excludedOrderIds = new ArrayList<>();
        Set<Long> affectedHandlerIds = new HashSet<>();
        affectedHandlerIds.add(targetHandler.getId());
        Set<Long> acknowledgedExcludedIds = normalizeAcknowledgedOrderIdSet(
                request.getAcknowledgedExcludedOrderIds(),
                normalizedIds,
                "담당자 지정 제외 확인 주문"
        );

        for (Long orderId : normalizedIds) {
            Order order = orderMap.get(orderId);

            if (order == null) {
                throw new IllegalArgumentException("주문을 찾을 수 없습니다. orderId=" + orderId);
            }

            validateBulkTargetOrder(order);

            if (!V2DeliveryMethodAssignmentPolicy.requiresHandler(order.getDeliveryMethod())) {
                excludedOrderIds.add(orderId);
                continue;
            }

            requireDeliveryDate(order);

            Member currentHandler = resolveAssignedDeliveryHandler(
                    order,
                    findDeliveryOrderIndex(order)
            );
            beforeHandlerLabels.put(orderId, memberLabel(currentHandler));
            beforeHandlerIds.put(orderId, currentHandler != null ? currentHandler.getId() : null);
            if (currentHandler != null && currentHandler.getId() != null) {
                affectedHandlerIds.add(currentHandler.getId());
            }

            changeTargets.add(order);
        }

        Set<Long> actualExcludedIds = new LinkedHashSet<>(excludedOrderIds);

        if (!actualExcludedIds.isEmpty() && !request.isExcludeUnavailable()) {
            throw new IllegalStateException(
                    "담당자 지정이 불가능한 배송수단이 포함되어 있습니다. "
                            + "제외 안내를 확인한 후 다시 진행해 주세요."
            );
        }

        if (!actualExcludedIds.equals(acknowledgedExcludedIds)) {
            throw new IllegalStateException(
                    "미리보기 이후 담당자 지정 가능 여부가 변경되었습니다. "
                            + "모달을 닫고 선택 주문을 다시 확인해 주세요."
            );
        }

        if (changeTargets.isEmpty()) {
            throw new IllegalStateException("담당자를 변경할 수 있는 주문이 없습니다.");
        }

        lockDeliveryHandlerIds(affectedHandlerIds);

        LocalDateTime now = LocalDateTime.now();
        for (Order order : changeTargets) {
            order.setAssignedDeliveryHandler(targetHandler);
            order.setAssignedDeliveryTeam(targetHandler.getTeamCategory());
            order.setUpdatedAt(now);
            // Keep every not-yet-processed order consistent with its existing index.
            orderRepository.saveAndFlush(order);
            deliveryOrderIndexService.ensureIndex(order);
        }

        deliveryOrderIndexRepository.flush();

        for (Order order : changeTargets) {
            changeRecorder.recordChangesWithAdditionalRecipients(
                    order,
                    OrderChangeSourceArea.DISPATCH,
                    loginMember,
                    "DISPATCH_HANDLER_BULK_CHANGE",
                    "출고팀 배송담당자 일괄 변경",
                    "/team/v2/dispatchList/api/orders/bulk-handler",
                    beforeHandlerIds.get(order.getId()) != null
                            ? List.of(beforeHandlerIds.get(order.getId()))
                            : List.of(),
                    OrderFieldChangeCommand.of(
                            "assignedDeliveryHandler",
                            "배송담당자",
                            beforeHandlerLabels.get(order.getId()),
                            memberLabel(targetHandler),
                            OrderWorkArea.DISPATCH,
                            OrderWorkArea.DELIVERY
                    )
            );
        }

        List<DispatchOrderRowDto> updatedRows = changeTargets.stream()
                .map(this::toDispatchOrderRowDto)
                .toList();

        return BulkHandlerChangeResponse.builder()
                .requestedCount(normalizedIds.size())
                .updatedCount(changeTargets.size())
                .excludedCount(excludedOrderIds.size())
                .updatedOrderIds(changeTargets.stream().map(Order::getId).toList())
                .excludedOrderIds(excludedOrderIds)
                .updatedRows(updatedRows)
                .build();
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public BulkDeliveryMethodPreviewResponse previewBulkDeliveryMethodChange(
            List<Long> orderIds,
            Long deliveryMethodId,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        List<Long> normalizedIds = normalizeIds(orderIds);

        if (normalizedIds.isEmpty()) {
            throw new IllegalArgumentException("배송수단을 변경할 주문을 1건 이상 선택해 주세요.");
        }

        if (deliveryMethodId == null) {
            throw new IllegalArgumentException("변경할 배송수단을 선택해 주세요.");
        }

        DeliveryMethod targetMethod = deliveryMethodRepository.findById(deliveryMethodId)
                .orElseThrow(() -> new IllegalArgumentException("변경할 배송수단을 찾을 수 없습니다."));

        boolean targetHandlerRequired = V2DeliveryMethodAssignmentPolicy.requiresHandler(targetMethod);
        Map<Long, Order> orderMap = findOrderMap(normalizedIds);

        List<BulkOrderInfoDto> assignmentRequiredOrders = new ArrayList<>();
        List<BulkOrderInfoDto> assignmentRemovalOrders = new ArrayList<>();
        List<BulkOrderInfoDto> preservedAssignmentOrders = new ArrayList<>();
        List<BulkOrderInfoDto> blockingOrders = new ArrayList<>();

        for (Long orderId : normalizedIds) {
            Order order = orderMap.get(orderId);

            if (order == null) {
                blockingOrders.add(missingBulkOrderInfo(orderId, "주문을 찾을 수 없습니다."));
                continue;
            }

            if (!isVisibleDispatchStatus(order.getStatus())) {
                blockingOrders.add(toBulkOrderInfo(order, "현재 상태에서는 출고팀 일괄 변경을 할 수 없습니다."));
                continue;
            }

            DeliveryOrderIndex existingIndex = findDeliveryOrderIndex(order);
            Member currentHandler = resolveAssignedDeliveryHandler(order, existingIndex);
            boolean hasCurrentAssignment = currentHandler != null || existingIndex != null;
            boolean currentHandlerRequired = V2DeliveryMethodAssignmentPolicy.requiresHandler(order.getDeliveryMethod());

            if (!targetHandlerRequired) {
                boolean assignmentRemovalConfirmationRequired =
                        currentHandlerRequired || hasCurrentAssignment;

                if (assignmentRemovalConfirmationRequired) {
                    assignmentRemovalOrders.add(toBulkOrderInfo(
                            order,
                            "변경 후 담당자 배정이 불필요하여 기존 담당자의 배정업무에서 삭제됩니다."
                    ));
                }
                continue;
            }

            if (order.getPreferredDeliveryDate() == null) {
                blockingOrders.add(toBulkOrderInfo(order, "배송희망일이 없어 담당자 배정 순번을 생성할 수 없습니다."));
                continue;
            }

            boolean explicitAssignmentRequired = !currentHandlerRequired
                    || !isSelectableDeliveryHandler(currentHandler);

            if (explicitAssignmentRequired) {
                assignmentRequiredOrders.add(toBulkOrderInfo(
                        order,
                        safeTextOrDash(targetMethod.getMethodName())
                                + "으로 변경하려면 이 주문의 배송 담당자를 선택해야 합니다."
                ));
            } else {
                preservedAssignmentOrders.add(toBulkOrderInfo(
                        order,
                        "기존 담당자 배정을 유지합니다."
                ));
            }
        }

        return BulkDeliveryMethodPreviewResponse.builder()
                .requestedCount(normalizedIds.size())
                .assignmentRequiredCount(assignmentRequiredOrders.size())
                .assignmentRemovalCount(assignmentRemovalOrders.size())
                .preservedAssignmentCount(preservedAssignmentOrders.size())
                .blockingCount(blockingOrders.size())
                .assignmentRemovalConfirmationRequired(!assignmentRemovalOrders.isEmpty())
                .targetMethod(toDeliveryMethodOptionDto(targetMethod))
                .assignmentRequiredOrders(assignmentRequiredOrders)
                .assignmentRemovalOrders(assignmentRemovalOrders)
                .preservedAssignmentOrders(preservedAssignmentOrders)
                .blockingOrders(blockingOrders)
                .build();
    }

    @Transactional("v2Tx")
    public BulkDeliveryMethodChangeResponse bulkChangeDeliveryMethod(
            BulkDeliveryMethodChangeRequest request,
            Member loginMember
    ) {
        validateDispatchTeamMember(loginMember);

        if (request == null) {
            throw new IllegalArgumentException("일괄 배송수단 변경 요청이 없습니다.");
        }

        List<Long> normalizedIds = normalizeIds(request.getOrderIds());

        if (normalizedIds.isEmpty()) {
            throw new IllegalArgumentException("배송수단을 변경할 주문을 1건 이상 선택해 주세요.");
        }

        if (request.getDeliveryMethodId() == null) {
            throw new IllegalArgumentException("변경할 배송수단을 선택해 주세요.");
        }

        DeliveryMethod targetMethod = deliveryMethodRepository.findById(request.getDeliveryMethodId())
                .orElseThrow(() -> new IllegalArgumentException("변경할 배송수단을 찾을 수 없습니다."));

        boolean targetHandlerRequired = V2DeliveryMethodAssignmentPolicy.requiresHandler(targetMethod);
        Map<Long, Long> assignmentMap = normalizeAssignmentMap(request.getAssignments(), normalizedIds);
        Set<Long> acknowledgedRemovalIds = normalizeAcknowledgedOrderIdSet(
                request.getAcknowledgedAssignmentRemovalOrderIds(),
                normalizedIds,
                "배정업무 삭제 확인 주문"
        );
        Map<Long, Member> handlerCache = new HashMap<>();
        Map<Long, Order> orderMap = findLockedOrderMap(normalizedIds);
        Map<Long, String> beforeMethodLabels = new LinkedHashMap<>();
        Map<Long, String> beforeHandlerLabelsForMethodChange = new LinkedHashMap<>();
        Map<Long, Long> beforeHandlerIdsForMethodChange = new LinkedHashMap<>();
        List<BulkDeliveryMethodPlan> plans = new ArrayList<>();
        List<Long> actualAssignmentRequiredOrderIds = new ArrayList<>();
        List<Long> actualRemovalOrderIds = new ArrayList<>();
        Set<Long> handlerIdsToLock = new HashSet<>();

        int assignmentCreatedCount = 0;
        int assignmentRemovedCount = 0;
        int assignmentPreservedCount = 0;

        for (Long orderId : normalizedIds) {
            Order order = orderMap.get(orderId);

            if (order == null) {
                throw new IllegalArgumentException("주문을 찾을 수 없습니다. orderId=" + orderId);
            }

            validateBulkTargetOrder(order);

            DeliveryOrderIndex existingIndex = findDeliveryOrderIndex(order);
            Member currentHandler = resolveAssignedDeliveryHandler(order, existingIndex);
            beforeMethodLabels.put(orderId, deliveryMethodLabel(order.getDeliveryMethod()));
            beforeHandlerLabelsForMethodChange.put(orderId, memberLabel(currentHandler));
            beforeHandlerIdsForMethodChange.put(orderId, currentHandler != null ? currentHandler.getId() : null);
            boolean hasCurrentAssignment = currentHandler != null || existingIndex != null;
            boolean currentHandlerRequired = V2DeliveryMethodAssignmentPolicy.requiresHandler(order.getDeliveryMethod());

            if (currentHandler != null && currentHandler.getId() != null) {
                handlerIdsToLock.add(currentHandler.getId());
            }

            if (!targetHandlerRequired) {
                boolean assignmentRemovalConfirmationRequired =
                        currentHandlerRequired || hasCurrentAssignment;

                if (assignmentRemovalConfirmationRequired) {
                    actualRemovalOrderIds.add(orderId);
                    assignmentRemovedCount++;
                }

                plans.add(new BulkDeliveryMethodPlan(order, null, true));
                continue;
            }

            requireDeliveryDate(order);

            Long requestedHandlerId = assignmentMap.get(orderId);
            boolean explicitAssignmentRequired = !currentHandlerRequired
                    || !isSelectableDeliveryHandler(currentHandler);

            Member nextHandler;
            if (explicitAssignmentRequired) {
                actualAssignmentRequiredOrderIds.add(orderId);

                if (requestedHandlerId == null) {
                    throw new IllegalArgumentException(
                            "담당자 선택이 필요한 주문이 있습니다. orderId=" + orderId
                    );
                }

                nextHandler = getValidatedDeliveryHandler(requestedHandlerId, handlerCache);
                assignmentCreatedCount++;
            } else {
                if (requestedHandlerId != null
                        && !requestedHandlerId.equals(currentHandler.getId())) {
                    throw new IllegalStateException(
                            "기존 담당자를 유지하는 주문의 담당자 정보가 변경되었습니다. "
                                    + "모달을 닫고 다시 확인해 주세요. orderId=" + orderId
                    );
                }

                nextHandler = currentHandler;
                assignmentPreservedCount++;
            }

            handlerIdsToLock.add(nextHandler.getId());
            plans.add(new BulkDeliveryMethodPlan(order, nextHandler, false));
        }

        Set<Long> actualAssignmentRequiredIds =
                new LinkedHashSet<>(actualAssignmentRequiredOrderIds);
        Set<Long> submittedAssignmentIds = new LinkedHashSet<>(assignmentMap.keySet());

        if (!actualAssignmentRequiredIds.equals(submittedAssignmentIds)) {
            throw new IllegalStateException(
                    "미리보기 이후 담당자 선택이 필요한 주문이 변경되었습니다. "
                            + "배송수단 변경 내용을 다시 확인해 주세요."
            );
        }

        Set<Long> actualRemovalIds = new LinkedHashSet<>(actualRemovalOrderIds);

        if (!actualRemovalIds.isEmpty() && !request.isConfirmAssignmentRemoval()) {
            throw new IllegalStateException(
                    "담당자 배정업무 삭제 안내를 확인한 후 다시 진행해 주세요."
            );
        }

        if (!actualRemovalIds.equals(acknowledgedRemovalIds)) {
            throw new IllegalStateException(
                    "미리보기 이후 배정업무 삭제 대상이 변경되었습니다. "
                            + "배송수단 변경 내용을 다시 확인해 주세요."
            );
        }

        lockDeliveryHandlerIds(handlerIdsToLock);

        LocalDateTime now = LocalDateTime.now();
        List<Order> saveTargets = new ArrayList<>();

        var customerSearchBefore = new java.util.HashMap<Long, com.dev.HiddenBATHAuto.orderv2.model.task.audit.CustomerOrderSearchSnapshot>();
        for (BulkDeliveryMethodPlan plan : plans) {
            Order order = plan.order();
            customerSearchBefore.put(order.getId(), com.dev.HiddenBATHAuto.orderv2.model.task.audit.CustomerOrderSearchSnapshot.from(order));
            retainAddressOnMethodChange(order, targetMethod);
            billing.checkShipping(order,targetMethod,order.getDeliveryCost());
            order.setDeliveryMethod(targetMethod);
            order.setAssignedDeliveryHandler(plan.removeAssignment() ? null : plan.handler());
            order.setAssignedDeliveryTeam(plan.removeAssignment() ? null : plan.handler().getTeamCategory());
            order.setUpdatedAt(now);
            saveTargets.add(order);
            // Validation and owner locks are complete before this loop starts.
            // Synchronize this order's index before changing the next order.
            orderRepository.saveAndFlush(order);
            if (plan.removeAssignment()) {
                deliveryOrderIndexService.removeIndex(order);
            } else {
                deliveryOrderIndexService.ensureIndex(order);
            }
        }

        deliveryOrderIndexRepository.flush();

        for (BulkDeliveryMethodPlan plan : plans) {
            Order order = plan.order();
            Member afterHandler = plan.removeAssignment() ? null : plan.handler();
            changeRecorder.recordChangesWithAdditionalRecipients(
                    order,
                    OrderChangeSourceArea.DISPATCH,
                    loginMember,
                    "DISPATCH_DELIVERY_METHOD_BULK_CHANGE",
                    "출고팀 배송수단 일괄 변경",
                    "/team/v2/dispatchList/api/orders/bulk-delivery-method",
                    beforeHandlerIdsForMethodChange.get(order.getId()) != null
                            ? List.of(beforeHandlerIdsForMethodChange.get(order.getId()))
                            : List.of(),
                    customerSearchBefore.get(order.getId()),
                    OrderFieldChangeCommand.of(
                            "deliveryMethod",
                            "배송수단",
                            beforeMethodLabels.get(order.getId()),
                            deliveryMethodLabel(targetMethod),
                            OrderWorkArea.DISPATCH,
                            OrderWorkArea.DELIVERY
                    ),
                    OrderFieldChangeCommand.of(
                            "assignedDeliveryHandler",
                            "배송담당자",
                            beforeHandlerLabelsForMethodChange.get(order.getId()),
                            memberLabel(afterHandler),
                            OrderWorkArea.DISPATCH,
                            OrderWorkArea.DELIVERY
                    )
            );
        }

        List<DispatchOrderRowDto> updatedRows = saveTargets.stream()
                .map(this::toDispatchOrderRowDto)
                .toList();

        return BulkDeliveryMethodChangeResponse.builder()
                .requestedCount(normalizedIds.size())
                .updatedCount(saveTargets.size())
                .assignmentCreatedCount(assignmentCreatedCount)
                .assignmentRemovedCount(assignmentRemovedCount)
                .assignmentPreservedCount(assignmentPreservedCount)
                .updatedOrderIds(saveTargets.stream().map(Order::getId).toList())
                .updatedRows(updatedRows)
                .build();
    }

    public void validateDispatchTeamMember(Member loginMember) {
        if (loginMember == null
                || loginMember.getTeam() == null
                || !DISPATCH_TEAM_NAME.equals(loginMember.getTeam().getName())) {
            throw new AccessDeniedException("출고팀만 접근할 수 있습니다.");
        }
    }

    private Map<Long, Order> findOrderMap(List<Long> orderIds) {
        Map<Long, Order> result = new LinkedHashMap<>();

        if (orderIds == null || orderIds.isEmpty()) {
            return result;
        }

        for (Order order : orderRepository.findAllById(orderIds)) {
            if (order != null && order.getId() != null) {
                result.put(order.getId(), order);
            }
        }

        return result;
    }

    private Map<Long, Order> findLockedOrderMap(List<Long> orderIds) {
        Map<Long, Order> result = new LinkedHashMap<>();

        if (orderIds == null || orderIds.isEmpty()) {
            return result;
        }

        List<Long> sortedIds = orderIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .sorted()
                .toList();

        for (Long orderId : sortedIds) {
            Order order = entityManager.find(
                    Order.class,
                    orderId,
                    LockModeType.PESSIMISTIC_WRITE
            );

            if (order != null) {
                result.put(orderId, order);
            }
        }

        return result;
    }

    private DeliveryOrderIndex findDeliveryOrderIndex(Order order) {
        if (order == null || order.getId() == null) {
            return null;
        }

        return deliveryOrderIndexRepository.findByOrder_Id(order.getId()).orElse(null);
    }

    private Member resolveAssignedDeliveryHandler(
            Order order,
            DeliveryOrderIndex deliveryOrderIndex
    ) {
        if (order != null && order.getAssignedDeliveryHandler() != null) {
            return order.getAssignedDeliveryHandler();
        }

        return deliveryOrderIndex != null
                ? deliveryOrderIndex.getDeliveryHandler()
                : null;
    }

    private LocalDate requireDeliveryDate(Order order) {
        if (order == null || order.getPreferredDeliveryDate() == null) {
            Long orderId = order != null ? order.getId() : null;
            throw new IllegalStateException("배송희망일이 없어 담당자를 배정할 수 없습니다. orderId=" + orderId);
        }

        return order.getPreferredDeliveryDate().toLocalDate();
    }

    private void validateBulkTargetOrder(Order order) {
        if (order == null) {
            throw new IllegalArgumentException("주문을 찾을 수 없습니다.");
        }

        if (!isVisibleDispatchStatus(order.getStatus())) {
            throw new IllegalStateException(
                    "출고관리 대상 상태가 아닙니다. orderId=" + order.getId()
            );
        }
    }

    private Member getValidatedDeliveryHandler(
            Long handlerId,
            Map<Long, Member> cache
    ) {
        if (handlerId == null) {
            throw new IllegalArgumentException("배송 담당자를 선택해 주세요.");
        }

        Member cached = cache != null ? cache.get(handlerId) : null;
        if (cached != null) {
            return cached;
        }

        Member handler = memberRepository.findById(handlerId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "배송 담당자를 찾을 수 없습니다. handlerId=" + handlerId
                ));

        validateDeliveryHandler(handler);

        if (cache != null) {
            cache.put(handlerId, handler);
        }

        return handler;
    }

    private boolean isSelectableDeliveryHandler(Member member) {
        return member != null
                && member.isEnabled()
                && member.getTeam() != null
                && DELIVERY_TEAM_NAME.equals(member.getTeam().getName());
    }

    private void lockDeliveryHandlerIds(Set<Long> handlerIds) {
        lockDeliveryHandlerIds(handlerIds, handlerIds);
    }

    private void lockDeliveryHandlerIds(Set<Long> handlerIds, Set<Long> assignmentHandlerIds) {
        if (handlerIds == null || handlerIds.isEmpty()) {
            return;
        }

        List<Long> sortedIds = handlerIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .sorted()
                .toList();

        for (Long handlerId : sortedIds) {
            queueStorage.lockQueue(handlerId);
            Member locked = entityManager.find(Member.class,handlerId);

            if (locked == null) {
                throw new IllegalArgumentException(
                        "배송 담당자를 찾을 수 없습니다. handlerId=" + handlerId
                );
            }

            if (assignmentHandlerIds.contains(handlerId)) {
                validateDeliveryHandler(locked);
            }
        }
    }

    private Set<Long> normalizeAcknowledgedOrderIdSet(
            List<Long> acknowledgedOrderIds,
            List<Long> selectedOrderIds,
            String fieldLabel
    ) {
        Set<Long> selectedSet = new LinkedHashSet<>(selectedOrderIds);
        Set<Long> result = new LinkedHashSet<>();

        if (acknowledgedOrderIds == null) {
            return result;
        }

        for (Long orderId : acknowledgedOrderIds) {
            if (orderId == null || orderId <= 0) {
                continue;
            }

            if (!selectedSet.contains(orderId)) {
                throw new IllegalArgumentException(
                        fieldLabel + "에 선택하지 않은 주문이 포함되어 있습니다. orderId=" + orderId
                );
            }

            result.add(orderId);
        }

        return result;
    }

    private Map<Long, Long> normalizeAssignmentMap(
            List<OrderHandlerAssignmentDto> assignments,
            List<Long> selectedOrderIds
    ) {
        Map<Long, Long> result = new LinkedHashMap<>();
        Set<Long> selectedSet = new HashSet<>(selectedOrderIds);

        if (assignments == null) {
            return result;
        }

        for (OrderHandlerAssignmentDto assignment : assignments) {
            if (assignment == null
                    || assignment.getOrderId() == null
                    || assignment.getDeliveryHandlerId() == null) {
                continue;
            }

            if (!selectedSet.contains(assignment.getOrderId())) {
                throw new IllegalArgumentException(
                        "선택하지 않은 주문의 담당자 정보가 포함되어 있습니다. orderId="
                                + assignment.getOrderId()
                );
            }

            Long previous = result.putIfAbsent(
                    assignment.getOrderId(),
                    assignment.getDeliveryHandlerId()
            );

            if (previous != null && !previous.equals(assignment.getDeliveryHandlerId())) {
                throw new IllegalArgumentException(
                        "한 주문에 서로 다른 담당자가 중복 지정되었습니다. orderId="
                                + assignment.getOrderId()
                );
            }
        }

        return result;
    }

    private DeliveryMethodOptionDto toDeliveryMethodOptionDto(DeliveryMethod deliveryMethod) {
        MethodGroup group = V2DeliveryMethodAssignmentPolicy.classify(deliveryMethod);

        return DeliveryMethodOptionDto.builder()
                .id(deliveryMethod != null ? deliveryMethod.getId() : null)
                .methodName(deliveryMethod != null
                        ? safeTextOrDash(deliveryMethod.getMethodName())
                        : "미지정")
                .methodGroup(group.name())
                .handlerRequired(V2DeliveryMethodAssignmentPolicy.requiresHandler(deliveryMethod))
                .build();
    }

    private BulkOrderInfoDto toBulkOrderInfo(Order order, String reason) {
        if (order == null) {
            return missingBulkOrderInfo(null, reason);
        }

        DispatchOrderRowDto row = toDispatchOrderRowDto(order);
        DeliveryOrderIndex deliveryOrderIndex = findDeliveryOrderIndex(order);
        Member handler = resolveAssignedDeliveryHandler(order, deliveryOrderIndex);

        return BulkOrderInfoDto.builder()
                .orderId(order.getId())
                .companyName(row.getCompanyName())
                .productName(row.getProductName())
                .deliveryMethodName(row.getDeliveryMethodName())
                .deliveryHandlerId(handler != null ? handler.getId() : null)
                .deliveryHandlerName(handler != null ? safeTextOrDash(handler.getName()) : null)
                .deliveryDate(order.getPreferredDeliveryDate() != null
                        ? order.getPreferredDeliveryDate().toLocalDate()
                        : null)
                .reason(reason)
                .build();
    }

    private BulkOrderInfoDto missingBulkOrderInfo(Long orderId, String reason) {
        return BulkOrderInfoDto.builder()
                .orderId(orderId)
                .companyName("-")
                .productName("-")
                .deliveryMethodName("미확인")
                .reason(reason)
                .build();
    }

    private String deliveryMethodName(Order order) {
        return order != null && order.getDeliveryMethod() != null
                ? safeTextOrDash(order.getDeliveryMethod().getMethodName())
                : "미지정";
    }

    private record BulkDeliveryMethodPlan(
            Order order,
            Member handler,
            boolean removeAssignment
    ) {
    }

    private record OrderManagementPlan(
            Order order,
            DeliveryMethod targetMethod,
            Member targetHandler,
            boolean siteDelivery,
            AddressInput address,
            String ordererName,
            String ordererPhone,
            String adminMemo,
            String beforeAdminMemo,
            int deliveryCost,
            boolean dispatchComplete,
            String beforeMethodLabel,
            String beforeHandlerLabel,
            Long beforeHandlerId,
            String beforeAddress,
            int beforeDeliveryCost,
            String beforeOrdererName,
            String beforeOrdererPhone,
            OrderStatus beforeStatus,
            LocalDateTime beforeDeliveryDate,
            LocalDateTime deliveryDate
    ) {
    }

    private AddressInput normalizeGeneralAddress(OrderManagementItemDto item) {
        return new AddressInput(
                cleanInput(item.getZipCode()),
                cleanInput(item.getDoName()),
                cleanInput(item.getSiName()),
                cleanInput(item.getGuName()),
                cleanInput(item.getRoadAddress()),
                cleanInput(item.getDetailAddress()),
                cleanInput(item.getJibunAddress())
        );
    }

    private AddressInput normalizeSiteAddress(OrderManagementItemDto item) {
        return new AddressInput(
                cleanInput(item.getSiteZipCode()),
                cleanInput(item.getSiteDoName()),
                cleanInput(item.getSiteSiName()),
                cleanInput(item.getSiteGuName()),
                cleanInput(item.getSiteRoadAddress()),
                cleanInput(item.getSiteDetailAddress()),
                cleanInput(item.getSiteJibunAddress())
        );
    }

    private AddressInput persistedGeneralAddress(Order order) {
        return new AddressInput(
                cleanInput(order.getZipCode()),
                cleanInput(order.getDoName()),
                cleanInput(order.getSiName()),
                cleanInput(order.getGuName()),
                cleanInput(order.getRoadAddress()),
                cleanInput(order.getDetailAddress()),
                cleanInput(order.getJibunAddress())
        );
    }

    private AddressInput persistedSiteAddress(Order order) {
        return new AddressInput(
                cleanInput(order.getSiteZipCode()),
                cleanInput(order.getSiteDoName()),
                cleanInput(order.getSiteSiName()),
                cleanInput(order.getSiteGuName()),
                cleanInput(order.getSiteRoadAddress()),
                cleanInput(order.getSiteDetailAddress()),
                cleanInput(order.getSiteJibunAddress())
        );
    }

    private AddressInput persistedActualAddress(Order order) {
        return V2DispatchDeliveryAddressPolicy.actual(persistedSiteAddress(order), persistedGeneralAddress(order));
    }

    private void retainAddressOnMethodChange(Order order, DeliveryMethod targetMethod) {
        if (isSiteDeliveryMethod(order.getDeliveryMethod()) == isSiteDeliveryMethod(targetMethod)) return;
        AddressInput address = persistedActualAddress(order);
        if (!address.hasDestination()) return; // Do not erase incomplete legacy data in a method-only API.
        if (isSiteDeliveryMethod(targetMethod)) applySiteAddress(order, address);
        else { applyGeneralAddress(order, address); clearSiteAddress(order); }
    }

    private void applyGeneralAddress(Order order, AddressInput address) {
        order.setZipCode(address.zipCode());
        order.setDoName(address.doName());
        order.setSiName(address.siName());
        order.setGuName(address.guName());
        order.setRoadAddress(address.roadAddress());
        order.setJibunAddress(address.jibunAddress());
        order.setDetailAddress(address.detailAddress());
    }

    private void applySiteAddress(Order order, AddressInput address) {
        order.setSiteZipCode(address.zipCode());
        order.setSiteDoName(address.doName());
        order.setSiteSiName(address.siName());
        order.setSiteGuName(address.guName());
        order.setSiteRoadAddress(address.roadAddress());
        order.setSiteJibunAddress(address.jibunAddress());
        order.setSiteDetailAddress(address.detailAddress());
    }

    private void clearSiteAddress(Order order) {
        order.setSiteZipCode(null);
        order.setSiteDoName(null);
        order.setSiteSiName(null);
        order.setSiteGuName(null);
        order.setSiteRoadAddress(null);
        order.setSiteJibunAddress(null);
        order.setSiteDetailAddress(null);
    }

    private boolean isSiteDeliveryMethod(DeliveryMethod method) {
        return method != null
                && V2DeliveryMethodAssignmentPolicy.containsKeyword(method.getMethodName(), "현장배송");
    }

    private String cleanInput(String value) {
        String clean = DeliveryAddressNormalizationUtil.cleanAddressComponent(value);
        return clean.isBlank() ? null : clean;
    }

    private List<Order> findDispatchOrdersForExcel(DispatchOrderSearchRequest request) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Order> cq = cb.createQuery(Order.class);
        Root<Order> orderRoot = cq.from(Order.class);

        Join<Order, Task> taskJoin = orderRoot.join("task", JoinType.LEFT);
        Join<Task, Member> requestedByJoin = taskJoin.join("requestedBy", JoinType.LEFT);
        Join<Member, Company> companyJoin = requestedByJoin.join("company", JoinType.LEFT);
        Join<Order, TeamCategory> categoryJoin = orderRoot.join("productCategory", JoinType.LEFT);
        Join<Order, DeliveryMethod> deliveryMethodJoin = orderRoot.join("deliveryMethod", JoinType.LEFT);
        Join<Order, OrderItem> orderItemJoin = orderRoot.join("orderItem", JoinType.LEFT);

        List<Predicate> predicates = new ArrayList<>();

        addCommonSearchPredicates(
                cb,
                predicates,
                orderRoot,
                requestedByJoin,
                companyJoin,
                categoryJoin,
                deliveryMethodJoin,
                orderItemJoin,
                request
        );

        Expression<Integer> statusSort = buildStatusSortExpression(cb, orderRoot);

        cq.select(orderRoot)
                .where(predicates.toArray(new Predicate[0]))
                .orderBy(
                        cb.asc(statusSort),
                        cb.desc(orderRoot.get("id"))
                );

        return entityManager.createQuery(cq).getResultList();
    }

    private void addCommonSearchPredicates(
            CriteriaBuilder cb,
            List<Predicate> predicates,
            Root<Order> orderRoot,
            Join<Task, Member> requestedByJoin,
            Join<Member, Company> companyJoin,
            Join<Order, TeamCategory> categoryJoin,
            Join<Order, DeliveryMethod> deliveryMethodJoin,
            Join<Order, OrderItem> orderItemJoin,
            DispatchOrderSearchRequest request
    ) {
        boolean orderIdRangeSearch = request.getOrderIdFrom() != null || request.getOrderIdTo() != null;
        OrderStatus selectedStatus = resolveDispatchSearchStatus(request.getStatus());
        if (selectedStatus != null) {
            predicates.add(cb.equal(orderRoot.get("status"), selectedStatus));
        } else {
            predicates.add(orderIdRangeSearch
                    ? orderRoot.get("status").in(
                            OrderStatus.CONFIRMED,
                            OrderStatus.PRODUCTION_DONE,
                            OrderStatus.DISPATCH_DONE,
                            OrderStatus.DELIVERY_DONE
                    )
                    : orderRoot.get("status").in(
                            OrderStatus.CONFIRMED,
                            OrderStatus.PRODUCTION_DONE,
                            OrderStatus.DISPATCH_DONE
                    ));
        }

        if (request.getOrderIdFrom() != null) {
            predicates.add(cb.greaterThanOrEqualTo(orderRoot.get("id"), request.getOrderIdFrom()));
        }
        if (request.getOrderIdTo() != null) {
            predicates.add(cb.lessThanOrEqualTo(orderRoot.get("id"), request.getOrderIdTo()));
        }

        if (request.getProductCategoryId() != null) {
            TeamCategory selectedCategory = entityManager.find(TeamCategory.class, request.getProductCategoryId());
            if (!isDispatchFilterCategory(selectedCategory)) {
                throw new IllegalArgumentException("출고팀 제품분류 필터는 7개 실제 제품 카테고리만 선택할 수 있습니다.");
            }
            predicates.add(cb.equal(
                    categoryJoin.get("id"),
                    request.getProductCategoryId()
            ));
        }

        String standard = safeText(request.getStandard()).toUpperCase();

        if ("STANDARD".equals(standard)) {
            predicates.add(cb.isTrue(orderRoot.get("standard")));
        } else if ("NON_STANDARD".equals(standard)) {
            predicates.add(cb.isFalse(orderRoot.get("standard")));
        }

        if (request.getOrderDate() != null) {
            LocalDate orderDate = request.getOrderDate();
            LocalDateTime start = orderDate.atStartOfDay();
            LocalDateTime end = orderDate.plusDays(1).atStartOfDay();

            predicates.add(cb.greaterThanOrEqualTo(orderRoot.get("preferredDeliveryDate"), start));
            predicates.add(cb.lessThan(orderRoot.get("preferredDeliveryDate"), end));
        }

        if ("BUSAN_VISIT".equals(safeText(request.getDeliveryMethodScope()).toUpperCase())) {
            Predicate visitDeliveryMethod = cb.equal(
                    cb.trim(deliveryMethodJoin.<String>get("methodName")),
                    "방문"
            );

            /*
             * 지방 조회 집합은 반드시 한 곳에서 같은 기준으로 계산합니다.
             * - 배송수단: 방문
             * - 부산 주소 또는 지정 사업자번호 업체
             *
             * 방문출고 일반 조회에서는 아래 집합을 그대로 제외하여
             * 같은 주문이 방문/지방 양쪽에 중복 노출되지 않도록 합니다.
             */
            predicates.add(cb.and(
                    visitDeliveryMethod,
                    buildLocalVisitMembershipPredicate(cb, orderRoot, companyJoin)
            ));
        } else if (request.getDeliveryMethodId() != null) {
            DeliveryMethod selectedDeliveryMethod = entityManager.find(
                    DeliveryMethod.class,
                    request.getDeliveryMethodId()
            );

            if (selectedDeliveryMethod == null) {
                throw new IllegalArgumentException("선택한 배송수단을 찾을 수 없습니다.");
            }

            predicates.add(cb.equal(
                    deliveryMethodJoin.get("id"),
                    request.getDeliveryMethodId()
            ));

            /*
             * 일반 '방문' 조회는 지방 조회 집합과 완전히 분리합니다.
             * 지정 업체가 부산 외 지역이어도 지방 조회 대상이므로 방문 조회에서는 제외합니다.
             */
            if (V2DeliveryMethodAssignmentPolicy.containsKeyword(
                    selectedDeliveryMethod.getMethodName(),
                    "방문"
            )) {
                predicates.add(cb.not(
                        buildLocalVisitMembershipPredicate(cb, orderRoot, companyJoin)
                ));
            }
        }

        addKeywordPredicate(
                cb,
                predicates,
                request,
                requestedByJoin,
                companyJoin,
                orderItemJoin
        );

        addAddressPredicate(
                cb,
                predicates,
                orderRoot,
                request
        );
    }


    private Predicate buildLocalVisitMembershipPredicate(
            CriteriaBuilder cb,
            Root<Order> orderRoot,
            Join<Member, Company> companyJoin
    ) {
        Expression<String> safeRoadAddress = cb.lower(cb.trim(
                cb.coalesce(orderRoot.<String>get("roadAddress"), "")
        ));
        Expression<String> safeBusinessNumber = cb.trim(
                cb.coalesce(companyJoin.<String>get("businessNumber"), "")
        );

        Predicate busanRoadAddress = cb.like(safeRoadAddress, "부산%");
        Predicate designatedCompany = safeBusinessNumber.in(
                LOCAL_VISIT_COMPANY_BUSINESS_NUMBERS
        );

        return cb.or(busanRoadAddress, designatedCompany);
    }

    private DispatchOrderSearchRequest normalizeSearchRequest(DispatchOrderSearchRequest request) {
        DispatchOrderSearchRequest normalized = request == null
                ? new DispatchOrderSearchRequest()
                : request;

        validateOrderIdRange(normalized.getOrderIdFrom(), normalized.getOrderIdTo());

        if (normalized.getSize() == null) {
            normalized.setSize(DEFAULT_SIZE);
        }

        if (isBlank(normalized.getStandard())) {
            normalized.setStandard("ALL");
        }

        String status = safeText(normalized.getStatus()).toUpperCase();
        if (status.isBlank()) {
            status = "ALL";
        }
        resolveDispatchSearchStatus(status);
        normalized.setStatus(status);

        String methodScope = safeText(normalized.getDeliveryMethodScope()).toUpperCase();
        if (!methodScope.isBlank() && !"BUSAN_VISIT".equals(methodScope)) {
            throw new IllegalArgumentException("배송수단 조회 범위가 올바르지 않습니다.");
        }
        normalized.setDeliveryMethodScope(methodScope);

        return normalized;
    }

    private OrderStatus resolveDispatchSearchStatus(String rawStatus) {
        String status = safeText(rawStatus).toUpperCase();
        if (status.isBlank() || "ALL".equals(status)) {
            return null;
        }

        OrderStatus selectedStatus;
        try {
            selectedStatus = OrderStatus.valueOf(status);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("주문 상태 조회 조건이 올바르지 않습니다.");
        }

        if (!DISPATCH_SEARCHABLE_STATUSES.contains(selectedStatus)) {
            throw new IllegalArgumentException("출고팀에서 조회할 수 없는 주문 상태입니다.");
        }
        return selectedStatus;
    }

    private void validateOrderIdRange(Long orderIdFrom, Long orderIdTo) {
        if (orderIdFrom != null && orderIdFrom <= 0) {
            throw new IllegalArgumentException("Order ID 시작값은 1 이상이어야 합니다.");
        }
        if (orderIdTo != null && orderIdTo <= 0) {
            throw new IllegalArgumentException("Order ID 종료값은 1 이상이어야 합니다.");
        }
        if (orderIdFrom != null && orderIdTo != null && orderIdFrom > orderIdTo) {
            throw new IllegalArgumentException("Order ID 시작값은 종료값보다 클 수 없습니다.");
        }
    }

    private int normalizeSize(Integer size) {
        if (size == null || size <= 0) {
            return DEFAULT_SIZE;
        }

        return Math.min(size, MAX_SIZE);
    }

    private boolean isDispatchFilterCategory(TeamCategory category) {
        if (category == null || category.getTeam() == null || category.getName() == null) {
            return false;
        }
        return java.util.Objects.equals(PRODUCTION_TEAM_ID, category.getTeam().getId())
                && DISPATCH_PRODUCT_CATEGORY_NAMES.contains(category.getName().trim());
    }

    private void addKeywordPredicate(
            CriteriaBuilder cb,
            List<Predicate> predicates,
            DispatchOrderSearchRequest request,
            Join<Task, Member> requestedByJoin,
            Join<Member, Company> companyJoin,
            Join<Order, OrderItem> orderItemJoin
    ) {
        String keyword = safeText(request.getKeyword());

        if (keyword.isBlank()) {
            return;
        }

        String keywordType = safeText(request.getKeywordType()).toUpperCase();
        String likeKeyword = "%" + keyword.toLowerCase() + "%";

        switch (keywordType) {
            case "MEMBER_NAME" -> predicates.add(cb.like(
                    cb.lower(requestedByJoin.get("name")),
                    likeKeyword
            ));
            case "MEMBER_USERNAME" -> predicates.add(cb.like(
                    cb.lower(requestedByJoin.get("username")),
                    likeKeyword
            ));
            case "MEMBER_PHONE" -> predicates.add(cb.like(
                    cb.lower(requestedByJoin.get("phone")),
                    likeKeyword
            ));
            case "MEMBER_EMAIL" -> predicates.add(cb.like(
                    cb.lower(requestedByJoin.get("email")),
                    likeKeyword
            ));
            case "COMPANY_NAME" -> predicates.add(cb.like(
                    cb.lower(companyJoin.get("companyName")),
                    likeKeyword
            ));
            case "PRODUCT_NAME" -> predicates.add(cb.like(
                    cb.lower(orderItemJoin.get("productName")),
                    likeKeyword
            ));
            case "SIZE" -> predicates.add(cb.like(
                    cb.lower(orderItemJoin.get("optionJson")),
                    likeKeyword
            ));
            default -> predicates.add(cb.or(
                    cb.like(cb.lower(companyJoin.get("companyName")), likeKeyword),
                    cb.like(cb.lower(requestedByJoin.get("name")), likeKeyword),
                    cb.like(cb.lower(requestedByJoin.get("username")), likeKeyword),
                    cb.like(cb.lower(requestedByJoin.get("phone")), likeKeyword),
                    cb.like(cb.lower(requestedByJoin.get("email")), likeKeyword),
                    cb.like(cb.lower(orderItemJoin.get("productName")), likeKeyword),
                    cb.like(cb.lower(orderItemJoin.get("optionJson")), likeKeyword)
            ));
        }
    }

    private void addAddressPredicate(
            CriteriaBuilder cb,
            List<Predicate> predicates,
            Root<Order> orderRoot,
            DispatchOrderSearchRequest request
    ) {
        String doName = safeText(request.getDoName());
        String siName = safeText(request.getSiName());
        String guName = safeText(request.getGuName());

        if (!doName.isBlank()) {
            predicates.add(cb.like(
                    cb.lower(orderRoot.get("doName")),
                    "%" + doName.toLowerCase() + "%"
            ));
        }

        if (!siName.isBlank()) {
            predicates.add(cb.like(
                    cb.lower(orderRoot.get("siName")),
                    "%" + siName.toLowerCase() + "%"
            ));
        }

        if (!guName.isBlank()) {
            predicates.add(cb.like(
                    cb.lower(orderRoot.get("guName")),
                    "%" + guName.toLowerCase() + "%"
            ));
        }
    }

    private Predicate buildCursorPredicate(
            CriteriaBuilder cb,
            Root<Order> orderRoot,
            Integer lastStatusSort,
            Long lastOrderId
    ) {
        if (lastStatusSort == null || lastOrderId == null) {
            return null;
        }

        Expression<Integer> statusSort = buildStatusSortExpression(cb, orderRoot);
        return cb.or(
                cb.greaterThan(statusSort, lastStatusSort),
                cb.and(
                        cb.equal(statusSort, lastStatusSort),
                        cb.lessThan(orderRoot.get("id"), lastOrderId)
                )
        );
    }

    private Expression<Integer> buildStatusSortExpression(
            CriteriaBuilder cb,
            Root<Order> orderRoot
    ) {
        return cb.<Integer>selectCase()
                .when(cb.equal(orderRoot.get("status"), OrderStatus.CONFIRMED), 1)
                .when(cb.equal(orderRoot.get("status"), OrderStatus.PRODUCTION_DONE), 2)
                .when(cb.equal(orderRoot.get("status"), OrderStatus.DISPATCH_DONE), 3)
                .when(cb.equal(orderRoot.get("status"), OrderStatus.DELIVERY_DONE), 4)
                .otherwise(99);
    }

    private DispatchOrderRowDto toDispatchOrderRowDto(Order order) {
        OrderItem item = order.getOrderItem();
        Map<String, Object> optionMap = parseOptionJson(productionText.managementJson(order));

        String optionProductName = pickFirstValue(optionMap, List.of(
                "제품",
                "제품명",
                "productName",
                "ProductName",
                "product_name"
        ));

        String itemProductName = item != null ? safeText(item.getProductName()) : "";
        String productName = firstNonBlank(optionProductName, itemProductName, "-");

        String color = firstNonBlank(
                pickFirstValue(optionMap, List.of("색상", "컬러", "color", "Color")),
                "-"
        );

        String sizeText = firstNonBlank(
                pickFirstValue(optionMap, List.of("사이즈", "규격", "size", "Size")),
                "-"
        );

        TeamCategory category = order.getProductCategory();
        DeliveryMethod deliveryMethod = order.getDeliveryMethod();

        DeliveryOrderIndex deliveryOrderIndex = deliveryOrderIndexRepository.findByOrder_Id(order.getId())
                .orElse(null);

        Member deliveryHandler = deliveryOrderIndex != null
                ? deliveryOrderIndex.getDeliveryHandler()
                : order.getAssignedDeliveryHandler();

        Member requestedBy = null;
        Company company = null;

        if (order.getTask() != null) {
            requestedBy = order.getTask().getRequestedBy();

            if (requestedBy != null) {
                company = requestedBy.getCompany();
            }
        }

        OrderStatus status = order.getStatus();

        return DispatchOrderRowDto.builder()
                .orderId(order.getId())
                .updatedAtToken(String.valueOf(order.getUpdatedAt()))
                .status(status != null ? status.name() : "")
                .statusLabel(status != null ? status.getLabel() : "-")
                .statusSort(statusSort(status))
                .dispatchCompletable(isDispatchCompletableStatus(status))
                .standard(order.isStandard())
                .standardLabel(order.isStandard() ? "규격" : "비규격")
                .productCategoryId(category != null ? category.getId() : null)
                .productCategoryName(category != null ? safeTextOrDash(category.getName()) : "-")
                .companyName(company != null ? safeTextOrDash(company.getCompanyName()) : "-")
                .memberName(requestedBy != null ? safeTextOrDash(requestedBy.getName()) : "-")
                .memberUsername(requestedBy != null ? safeTextOrDash(requestedBy.getUsername()) : "-")
                .memberPhone(requestedBy != null ? safeTextOrDash(requestedBy.getPhone()) : "-")
                .memberEmail(requestedBy != null ? safeTextOrDash(requestedBy.getEmail()) : "-")
                .productName(productName)
                .color(color)
                .sizeText(sizeText)
                .quantity(order.getQuantity())
                .adminMemo(safeTextOrDash(order.getAdminMemo()))
                .adminMemoValue(order.getAdminMemo())
                .deliveryMethodId(deliveryMethod != null ? deliveryMethod.getId() : null)
                .deliveryMethodName(deliveryMethod != null ? safeTextOrDash(deliveryMethod.getMethodName()) : "미지정")
                .deliveryHandlerId(deliveryHandler != null ? deliveryHandler.getId() : null)
                .deliveryHandlerName(deliveryHandler != null ? safeTextOrDash(deliveryHandler.getName()) : null)
                .deliveryOrderIndex(deliveryOrderIndex != null ? deliveryOrderIndex.getOrderIndex() : null)
                .zipCode(safeText(order.getZipCode()))
                .doName(safeText(order.getDoName()))
                .siName(safeText(order.getSiName()))
                .guName(safeText(order.getGuName()))
                .roadAddress(safeText(order.getRoadAddress()))
                .jibunAddress(safeText(order.getJibunAddress()))
                .detailAddress(safeText(order.getDetailAddress()))
                .fullAddress(buildFullAddress(order))
                .actualJibunAddress(safeText(order.getActualDeliveryJibunAddress()))
                .siteZipCode(safeText(order.getSiteZipCode()))
                .siteDoName(safeText(order.getSiteDoName()))
                .siteSiName(safeText(order.getSiteSiName()))
                .siteGuName(safeText(order.getSiteGuName()))
                .siteRoadAddress(safeText(order.getSiteRoadAddress()))
                .siteJibunAddress(safeText(order.getSiteJibunAddress()))
                .siteDetailAddress(safeText(order.getSiteDetailAddress()))
                .siteFullAddress(buildSiteAddress(order))
                .ordererName(safeText(order.getOrdererName()))
                .ordererPhone(safeText(order.getOrdererPhone()))
                .deliveryCost(order.getDeliveryCost())
                .preferredDeliveryDateText(order.getPreferredDeliveryDate() != null
                        ? order.getPreferredDeliveryDate().toLocalDate().toString()
                        : "")
                .createdAtText(formatDateTime(order.getCreatedAt()))
                .build();
    }

    private DeliveryMethodDto toDeliveryMethodDto(
            DeliveryMethod deliveryMethod,
            DeliveryOrderIndex deliveryOrderIndex
    ) {
        if (deliveryMethod == null) {
            return DeliveryMethodDto.builder()
                    .id(null)
                    .methodName("미지정")
                    .methodPrice(0)
                    .directDelivery(false)
                    .build();
        }

        Member handler = deliveryOrderIndex != null
                ? deliveryOrderIndex.getDeliveryHandler()
                : null;

        return DeliveryMethodDto.builder()
                .id(deliveryMethod.getId())
                .methodName(safeTextOrDash(deliveryMethod.getMethodName()))
                .methodPrice(deliveryMethod.getMethodPrice())
                .directDelivery(isDirectDelivery(deliveryMethod))
                .deliveryHandlerId(handler != null ? handler.getId() : null)
                .deliveryHandlerName(handler != null ? safeTextOrDash(handler.getName()) : null)
                .deliveryOrderIndex(deliveryOrderIndex != null ? deliveryOrderIndex.getOrderIndex() : null)
                .build();
    }

    private Map<String, Object> parseOptionJson(String optionJson) {
        if (optionJson == null || optionJson.isBlank()) {
            return Collections.emptyMap();
        }

        try {
            return objectMapper.readValue(
                    optionJson,
                    new TypeReference<LinkedHashMap<String, Object>>() {}
            );
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private String pickFirstValue(Map<String, Object> map, List<String> keys) {
        if (map == null || map.isEmpty() || keys == null || keys.isEmpty()) {
            return "";
        }

        for (String key : keys) {
            if (key == null) {
                continue;
            }

            Object value = map.get(key);
            String text = safeText(value);

            if (!text.isBlank()) {
                return text;
            }
        }

        return "";
    }

    private void validateDeliveryHandler(Member deliveryHandler) {
        if (deliveryHandler == null) {
            throw new IllegalArgumentException("배송 담당자를 찾을 수 없습니다.");
        }

        if (!deliveryHandler.isEnabled()) {
            throw new IllegalArgumentException("비활성화된 배송 담당자는 선택할 수 없습니다.");
        }

        if (deliveryHandler.getTeam() == null
                || !DELIVERY_TEAM_NAME.equals(deliveryHandler.getTeam().getName())) {
            throw new IllegalArgumentException("배송팀 소속 멤버만 배송 담당자로 선택할 수 있습니다.");
        }
    }

    private boolean isDirectDelivery(DeliveryMethod deliveryMethod) {
        return deliveryMethod != null
                && V2DeliveryMethodAssignmentPolicy.containsKeyword(
                        deliveryMethod.getMethodName(),
                        "직배송"
                );
    }

    private boolean isVisibleDispatchStatus(OrderStatus status) {
        return status == OrderStatus.CONFIRMED
                || status == OrderStatus.PRODUCTION_DONE
                || status == OrderStatus.DISPATCH_DONE;
    }

    private boolean isDispatchCompletableStatus(OrderStatus status) {
        return status == OrderStatus.PRODUCTION_DONE;
    }

    private int statusSort(OrderStatus status) {
        if (status == OrderStatus.CONFIRMED) {
            return 1;
        }

        if (status == OrderStatus.PRODUCTION_DONE) {
            return 2;
        }

        if (status == OrderStatus.DISPATCH_DONE) {
            return 3;
        }

        if (status == OrderStatus.DELIVERY_DONE) {
            return 4;
        }

        return 99;
    }

    private List<Long> normalizeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }

        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();

        for (Long id : ids) {
            if (id != null && id > 0) {
                uniqueIds.add(id);
            }
        }

        return new ArrayList<>(uniqueIds);
    }

    private String buildFullAddress(Order order) {
        if (order == null) {
            return "-";
        }

        return order.getActualDeliveryAddressDisplay();
    }

    private String buildSiteAddress(Order order) {
        if (order == null) {
            return "-";
        }
        return DeliveryAddressNormalizationUtil.build(
                order.getSiteZipCode(),
                order.getSiteDoName(),
                order.getSiteSiName(),
                order.getSiteGuName(),
                order.getSiteRoadAddress(),
                order.getSiteDetailAddress()
        ).display();
    }

    private String formatDateTime(LocalDateTime dateTime) {
        if (dateTime == null) {
            return "-";
        }

        return dateTime.format(DATE_TIME_FORMATTER);
    }

    private String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }

        for (String value : values) {
            String text = safeText(value);

            if (!text.isBlank()) {
                return text;
            }
        }

        return "";
    }

    private String deliveryMethodLabel(DeliveryMethod method) {
        if (method == null) return "미지정";
        return safeTextOrDash(method.getMethodName());
    }

    private String memberLabel(Member member) {
        if (member == null) return "미배정";
        String name = member.getName() != null ? member.getName().trim() : "";
        String username = member.getUsername() != null ? member.getUsername().trim() : "";
        if (!name.isEmpty() && !username.isEmpty()) return name + "(" + username + ")";
        if (!name.isEmpty()) return name;
        if (!username.isEmpty()) return username;
        return member.getId() != null ? "MEMBER-" + member.getId() : "미배정";
    }

    private String safeTextOrDash(Object value) {
        String text = safeText(value);
        return text.isBlank() ? "-" : text;
    }

    private String safeText(Object value) {
        if (value == null) {
            return "";
        }

        return String.valueOf(value).trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isBlank();
    }

    private void configurePrint(Sheet sheet) {
        sheet.setFitToPage(true);
        sheet.setAutobreaks(true);
        sheet.createFreezePane(0, 3);

        sheet.setRepeatingRows(new CellRangeAddress(0, 2, -1, -1));

        PrintSetup printSetup = sheet.getPrintSetup();
        printSetup.setLandscape(true);
        printSetup.setPaperSize(PrintSetup.A4_PAPERSIZE);
        printSetup.setFitWidth((short) 1);
        printSetup.setFitHeight((short) 0);

        sheet.setMargin(PageMargin.LEFT, 0.25);
        sheet.setMargin(PageMargin.RIGHT, 0.25);
        sheet.setMargin(PageMargin.TOP, 0.45);
        sheet.setMargin(PageMargin.BOTTOM, 0.45);
    }

    private void createExcelSheet(
            Workbook workbook,
            Sheet sheet,
            List<DispatchOrderRowDto> rows,
            DispatchOrderSearchRequest request
    ) {
        CellStyle titleStyle = createTitleStyle(workbook);
        CellStyle infoStyle = createInfoStyle(workbook);
        CellStyle headerStyle = createHeaderStyle(workbook);
        CellStyle bodyStyle = createBodyStyle(workbook);
        CellStyle centerStyle = createCenterStyle(workbook);
        CellStyle memoStyle = createMemoStyle(workbook);

        int rowIndex = 0;

        Row titleRow = sheet.createRow(rowIndex++);
        titleRow.setHeightInPoints(24);

        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue("출고팀 업무현황");
        titleCell.setCellStyle(titleStyle);

        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 12));

        Row infoRow = sheet.createRow(rowIndex++);
        infoRow.setHeightInPoints(18);

        Cell infoCell = infoRow.createCell(0);
        infoCell.setCellValue(buildExcelConditionText(request, rows.size()));
        infoCell.setCellStyle(infoStyle);

        sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, 12));

        Row headerRow = sheet.createRow(rowIndex++);
        headerRow.setHeightInPoints(22);

        String[] headers = {
                "오더ID",
                "상태",
                "카테고리",
                "거래처",
                "멤버",
                "품목명",
                "색상",
                "규격",
                "수량",
                "관리자 메모",
                "배송수단",
                "배송 담당자",
                "주소"
        };

        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        for (DispatchOrderRowDto dto : rows) {
            Row row = sheet.createRow(rowIndex++);
            row.setHeightInPoints(38);

            createCell(row, 0, "#" + safeText(dto.getOrderId()), centerStyle);
            createCell(row, 1, dto.getStatusLabel(), centerStyle);
            createCell(row, 2, dto.getProductCategoryName(), bodyStyle);
            createCell(row, 3, dto.getCompanyName(), bodyStyle);
            createCell(row, 4, dto.getMemberName() + " / " + dto.getMemberUsername(), bodyStyle);
            createCell(row, 5, dto.getProductName(), bodyStyle);
            createCell(row, 6, dto.getColor(), bodyStyle);
            createCell(row, 7, dto.getSizeText(), bodyStyle);
            createCell(row, 8, String.valueOf(dto.getQuantity()), centerStyle);
            createCell(row, 9, dto.getAdminMemo(), memoStyle);
            createCell(row, 10, dto.getDeliveryMethodName(), bodyStyle);
            createCell(row, 11, buildDeliveryHandlerText(dto), bodyStyle);
            createCell(row, 12, dto.getFullAddress(), memoStyle);
        }

        int[] widths = {
                10, 12, 14, 20, 20, 24, 12, 20, 8, 34, 14, 18, 38
        };

        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
    }

    private String buildExcelConditionText(
            DispatchOrderSearchRequest request,
            int count
    ) {
        List<String> conditions = new ArrayList<>();

        conditions.add("출력일: " + LocalDate.now());
        conditions.add("총 " + count + "건");

        if (request != null && request.getOrderDate() != null) {
            conditions.add("출고일: " + request.getOrderDate());
        }

        if (request != null && !safeText(request.getKeyword()).isBlank()) {
            conditions.add("검색어: " + request.getKeyword());
        }

        return String.join(" | ", conditions);
    }

    private String buildDeliveryHandlerText(DispatchOrderRowDto dto) {
        if (dto == null || safeText(dto.getDeliveryHandlerName()).isBlank()) {
            return "-";
        }

        if (dto.getDeliveryOrderIndex() == null) {
            return dto.getDeliveryHandlerName();
        }

        return dto.getDeliveryHandlerName() + " / 순번 " + dto.getDeliveryOrderIndex();
    }

    private void createCell(
            Row row,
            int columnIndex,
            String value,
            CellStyle style
    ) {
        Cell cell = row.createCell(columnIndex);
        cell.setCellValue(safeTextOrDash(value));
        cell.setCellStyle(style);
    }

    private CellStyle createTitleStyle(Workbook workbook) {
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 15);

        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);

        return style;
    }

    private CellStyle createInfoStyle(Workbook workbook) {
        Font font = workbook.createFont();
        font.setFontHeightInPoints((short) 9);

        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.LEFT);
        style.setVerticalAlignment(VerticalAlignment.CENTER);

        return style;
    }

    private CellStyle createHeaderStyle(Workbook workbook) {
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 9);
        font.setColor(IndexedColors.WHITE.getIndex());

        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_50_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);

        applyThinBorder(style);

        return style;
    }

    private CellStyle createBodyStyle(Workbook workbook) {
        Font font = workbook.createFont();
        font.setFontHeightInPoints((short) 9);

        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.LEFT);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);

        applyThinBorder(style);

        return style;
    }

    private CellStyle createCenterStyle(Workbook workbook) {
        CellStyle style = createBodyStyle(workbook);
        style.setAlignment(HorizontalAlignment.CENTER);

        return style;
    }

    private CellStyle createMemoStyle(Workbook workbook) {
        CellStyle style = createBodyStyle(workbook);
        style.setVerticalAlignment(VerticalAlignment.TOP);
        style.setWrapText(true);

        return style;
    }

    private void applyThinBorder(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
    }
}
