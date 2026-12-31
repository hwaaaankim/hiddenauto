package com.dev.HiddenBATHAuto.controller.page;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;


import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dev.HiddenBATHAuto.orderv2.dto.task.NonStandardTaskListCompanyDeliveryAddressOptionDto;
import com.dev.HiddenBATHAuto.orderv2.dto.task.NonStandardTaskListCompanyMemberOptionDto;
import com.dev.HiddenBATHAuto.orderv2.dto.task.NonStandardTaskListCompanyOptionDto;
import com.dev.HiddenBATHAuto.orderv2.dto.task.NonStandardTaskListCompanyOrdererInfoOptionDto;
import com.dev.HiddenBATHAuto.orderv2.dto.task.NonStandardTaskListOrderImageDto;
import com.dev.HiddenBATHAuto.orderv2.dto.task.NonStandardTaskListOrderRowDto;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderWorkArea;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;
import com.dev.HiddenBATHAuto.orderv2.model.auth.CompanyDeliveryAddress;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.auth.MemberRole;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.model.auth.TeamCategory;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderImage;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderItem;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CompanyDeliveryAddressRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CompanyOrdererInfoRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CompanyRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2MemberRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2TeamCategoryRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.caculate.V2DeliveryMethodRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderImageRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2TaskRepository;
import com.dev.HiddenBATHAuto.orderv2.utils.DeliveryAddressNormalizationUtil;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2NonStandardOrderItemService;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderChangeAuditService;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderUpdateService;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2TaskCompanyNoteArchive;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2NonStandardTaskListViewService;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderStatusService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Controller
@RequestMapping("/management/v2")
@RequiredArgsConstructor
public class V2ManagementController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;

    private final com.dev.HiddenBATHAuto.orderv2.V2OrderAssets answerFiles;
    private final com.dev.HiddenBATHAuto.orderv2.V2Dashboard board;
    private final com.dev.HiddenBATHAuto.orderv2.service.productOrderAdd.V2DeliveryHandlerAutoAssignService regionSuggestions;

    @PostMapping("/nonStandardTaskList/handler-suggestions")
    @ResponseBody
    @org.springframework.transaction.annotation.Transactional(transactionManager="v2Tx", readOnly=true)
    public Map<Long,Long> suggestHandlers(@RequestBody List<Long> ids) {
        if(ids==null || ids.isEmpty() || ids.size()>100 || ids.stream().anyMatch(Objects::isNull))return Map.of();
        Map<Long,Long> result=new java.util.LinkedHashMap<>();
        record Area(String province,String city,String district){}
        Map<Area,Optional<Member>> matches=new java.util.HashMap<>();
        for(Order order:orderRepository.findAllById(ids)){
            if(order.getStatus()!=OrderStatus.REQUESTED || order.getAssignedDeliveryHandler()!=null ||
                    !com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryMethodAssignmentPolicy
                            .isDirectOrSite(order.getDeliveryMethod()))continue;
            Area key=order.hasMeaningfulSiteDeliveryAddress()
                    ?new Area(order.getSiteDoName(),order.getSiteSiName(),order.getSiteGuName())
                    :new Area(order.getDoName(),order.getSiName(),order.getGuName());
            matches.computeIfAbsent(key,area->regionSuggestions.findRandomDeliveryHandler(
                    area.province(),area.city(),area.district()))
                    .ifPresent(member->result.put(order.getId(),member.getId()));
        }
        return result;
    }

    private final com.dev.HiddenBATHAuto.orderv2.V2OrderRecords records;

	private final V2TaskRepository taskRepository;
    private final com.dev.HiddenBATHAuto.orderv2.V2StorePreviewAccess returnAccess;

    @GetMapping("/returns")
    public String returnList(@org.springframework.web.bind.annotation.RequestParam(defaultValue="0") int page,
            jakarta.servlet.http.HttpSession session, Model model) {
        page=Math.max(0,page);
        var rows=records.queue(page);
        model.addAttribute("rows",rows.stream().limit(30).toList());
        model.addAttribute("page",page);
        model.addAttribute("more",rows.size()>30);
        model.addAttribute("returnToken",returnAccess.token(session));
        return "administration/v2/management/returns";
    }

    @org.springframework.web.bind.annotation.PostMapping("/returns/{orderId}")
    public String reviewReturn(@PathVariable long orderId, jakarta.servlet.http.HttpSession session,
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.dev.HiddenBATHAuto.model.auth.PrincipalDetails actor,
            @org.springframework.web.bind.annotation.RequestParam String token,
            @org.springframework.web.bind.annotation.RequestParam String decision,
            @org.springframework.web.bind.annotation.RequestParam String responseText) {
        returnAccess.check(session,token);
        records.review(orderId,actor.getId(),decision,responseText);
        return "redirect:/management/v2/returns";
    }
	private final V2OrderRepository orderRepository;
	private final V2MemberRepository memberRepository;
	private final V2DeliveryMethodRepository deliveryMethodRepository;
	private final V2TeamCategoryRepository teamCategoryRepository;

	private final V2CompanyRepository companyRepository;
	private final V2CompanyDeliveryAddressRepository companyDeliveryAddressRepository;
	private final V2CompanyOrdererInfoRepository companyOrdererInfoRepository;
	private final V2OrderImageRepository orderImageRepository;
    @org.springframework.beans.factory.annotation.Value("${spring.upload.path}")
    private String v2UploadRoot;

	private final ObjectMapper objectMapper;
	private final V2NonStandardOrderItemService nonStandardOrderItemService;
	private final V2OrderStatusService orderStatusService;
	// ✅ 추가 서비스

	private final V2NonStandardTaskListViewService nonStandardTaskListViewService;
	private final V2OrderChangeAuditService orderChangeAuditService;
    private final V2TaskCompanyNoteArchive taskCompanyNoteArchive;

	private static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyy-MM-dd");
	private static final Long MANAGEMENT_MIRROR_CUTTING_FILTER_VALUE = -9000001L;
	private static final String MANAGEMENT_MIRROR_CUTTING_FILTER_LABEL = "재단(거울)";
	private static final String MANAGEMENT_TEAM_NAME = "관리팀";
	private static final Long PRODUCTION_TEAM_ID = 2L;
	private static final List<String> MANAGEMENT_REAL_PRODUCT_CATEGORY_NAMES = List.of(
			"슬라이드장",
			"상부장",
			"하부장",
			"플랩장",
			"거울",
			"LED거울",
			"욕실용품"
	);


	/*
	 * ========================================================= nonStandardTaskList
	 * - 목록은 가볍게 조회 - 넓게보기는 오더 1건 기준 AJAX fragment 로딩 - 대리점 변경 시 company-options
	 * AJAX로 새 회사의 신청자/배송지/주문자 정보 로딩
	 * =========================================================
	 */

	public record NonStandardTaskListCompanyOptionsResponse(boolean success,
			NonStandardTaskListCompanyOptionDto company, List<NonStandardTaskListCompanyMemberOptionDto> members,
			List<NonStandardTaskListCompanyDeliveryAddressOptionDto> deliveryAddresses,
			List<NonStandardTaskListCompanyOrdererInfoOptionDto> orderers) {
	}

	public record NonStandardTaskBulkConfirmOrderRequest(Long orderId, Long deliveryHandlerId) {
	}

	public record NonStandardTaskBulkConfirmRequest(List<NonStandardTaskBulkConfirmOrderRequest> orders) {
	}

	private record NonStandardTaskListFilterItem(String label, String value) {
	}

	@GetMapping("/nonStandardTaskList")
	public String nonStandardTaskList(@RequestParam(required = false, defaultValue = "") String keyword,
            @RequestParam(required = false) String keywordFields,
            @RequestParam(required = false) String keywordMatch,
            @RequestParam(required = false) Long deliveryMethodId,
			@RequestParam(required = false) String orderIdFrom,
			@RequestParam(required = false) String orderIdTo,
			@RequestParam(required = false) String orderId,
			@RequestParam(required = false) String productName,
			@RequestParam(required = false, defaultValue = "delivery") String dateCriteria,
            @RequestParam(required = false) String dateMode,
			@RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate,
			@RequestParam(required = false, defaultValue = "all") String productCategoryId,
			@RequestParam(required = false, defaultValue = "all") String orderStatus,
			@RequestParam(required = false, defaultValue = "all") String standard,
			@RequestParam(required = false) String sortState,
			@RequestParam(required = false) String sortField,
			@RequestParam(required = false) String sortDir,
			@PageableDefault(size = 100) Pageable pageable,
			@AuthenticationPrincipal PrincipalDetails principal,
			HttpServletRequest request, Model model) {
		String finalDateCriteria = normalizeDateCriteria(dateCriteria);
		boolean hasExplicitDateRange = request.getParameterMap().containsKey("startDate")
				|| request.getParameterMap().containsKey("endDate");
		if (!hasExplicitDateRange && !"all".equals(finalDateCriteria)) {
			String today = LocalDate.now().format(YMD);
			startDate = today;
			endDate = today;
		}

		DateRange range = buildDateRangeForCriteria(finalDateCriteria, startDate, endDate);

		Boolean standardBool = parseStandardOrNull(standard);
		boolean mirrorCuttingOnly = isManagementMirrorCuttingFilter(productCategoryId);
		Long categoryId = mirrorCuttingOnly ? null : resolveManagementRealProductCategoryId(productCategoryId);
		OrderStatus statusEnum = parseOrderStatusOrNullWithDefault(orderStatus, OrderStatus.REQUESTED);
		OrderIdRangeFilter orderIdRange = resolveOrderIdRange(orderIdFrom, orderIdTo, orderId);
		Long finalOrderIdFrom = orderIdRange.from();
		Long finalOrderIdTo = orderIdRange.to();
		String finalProductName = normalizeNullableSearchText(productName);
		String finalKeyword = normalizeNullableSearchText(keyword);
        if (finalKeyword == null && finalProductName != null && keywordFields == null) {
            finalKeyword = finalProductName; finalProductName = null; keywordFields = "product";
        }
        var keywordFilter = com.dev.HiddenBATHAuto.orderv2.service.order.V2ManagementOrderKeyword.of(finalKeyword, keywordFields, keywordMatch);
        keywordFields = keywordFilter.csv(); keywordMatch = keywordFilter.and() ? "AND" : "OR";


		List<NonStandardTaskListSortCriterion> activeSortCriteria =
				resolveNonStandardTaskListSortCriteria(sortState, sortField, sortDir);
		Sort resolvedSort = buildNonStandardTaskListSort(activeSortCriteria);

		Pageable sortedPageable = PageRequest.of(
				Math.max(pageable.getPageNumber(), 0),
				pageable.getPageSize(),
				resolvedSort
		);

		Page<Order> orders = orderRepository.findFilteredOrdersWithOrderIdRangeAndProductName(
				finalKeyword,
				finalOrderIdFrom,
				finalOrderIdTo,
				finalProductName,
				finalDateCriteria,
				range.getStart(),
				range.getEnd(),
				categoryId,
				mirrorCuttingOnly,
				statusEnum,
				standardBool,
                keywordFields, keywordMatch, deliveryMethodId,
				sortedPageable
		);

		/*
		 * 속도 개선: 목록에서는 화면에 바로 보이는 데이터만 DTO로 변환합니다. 상세 수정용 회사/회원/주소/주문자 데이터는 넓게보기 AJAX에서
		 * 오더 단위로 가져옵니다.
		 */
		Page<NonStandardTaskListOrderRowDto> orderRows = orders.map(nonStandardTaskListViewService::toRow);

        List<Long> currentOrderIds = orders.getContent().stream()
                .map(Order::getId)
                .filter(java.util.Objects::nonNull)
                .toList();

        var f=keywordFilter;
        board.admin(model,orderRepository.matchingIds(f.pattern(),f.company(),f.requester(),f.product(),f.address(),f.and(),
                finalOrderIdFrom,finalOrderIdTo,finalProductName,finalDateCriteria,range.getStart(),range.getEnd(),
                categoryId,mirrorCuttingOnly,statusEnum,standardBool,deliveryMethodId),currentOrderIds);
        // 상세/일괄보기는 등록 이력까지 기존 그대로 사용합니다.
        model.addAttribute("latestOrderChangeMap",
                orderChangeAuditService.getLatestChangeMap(currentOrderIds));
        // 일반 목록의 한 줄 변경표시에서는 신규 등록 이벤트만 제외합니다.
        model.addAttribute("latestListOrderChangeMap",
                orderChangeAuditService.getLatestListChangeMap(currentOrderIds));
        model.addAttribute("productionCheckAggregateMap",
                orderChangeAuditService.getCheckAggregateMap(currentOrderIds, OrderWorkArea.PRODUCTION));

		int currentPage1 = orders.getPageable().getPageNumber() + 1;
		int startPageNum = Math.max(1, currentPage1 - 4);
		int endPageNum = Math.min(orders.getTotalPages(), currentPage1 + 4);

		model.addAttribute("orders", orders);
		model.addAttribute("orderRows", orderRows);

		/*
		 * 일괄보기는 최초 페이지 로딩 때 전체 카드를 만들지 않습니다. 버튼 클릭 시 /nonStandardTaskList/bulk-fragment
		 * 에서 별도 로딩합니다.
		 */
		model.addAttribute("bulkOrderRows", List.of());
		model.addAttribute("readonlyListRows", List.of());
		model.addAttribute("readonlyListHasNext", false);
		model.addAttribute("readonlyListPage", -1);
		// 일괄보기 대상은 검색 전체 건수가 아니라 현재 페이지에 실제 표시된 주문만 사용합니다.
		model.addAttribute("bulkOrderCount", orders.getNumberOfElements());

		model.addAttribute("startPage", startPageNum);
		model.addAttribute("endPage", endPageNum);

		model.addAttribute("productionTeamCategories", buildManagementProductCategoryOptions());
		model.addAttribute("mirrorCuttingFilterValue", MANAGEMENT_MIRROR_CUTTING_FILTER_VALUE);
		model.addAttribute("mirrorCuttingFilterLabel", MANAGEMENT_MIRROR_CUTTING_FILTER_LABEL);
		model.addAttribute("orderStatuses", OrderStatus.values());

		/*
		 * 상세 수정용 배송수단/회사/주소 데이터는 order-detail-fragment에서 내려갑니다.
		 * 배송팀 멤버는 고객 발주 일괄 컨펌 모달의 담당자 선택지로 사용하므로 활성 멤버만 제공합니다.
		 */
		model.addAttribute("deliveryMethods", deliveryMethodRepository.findAll());
        model.addAttribute("deliveryMethodId", deliveryMethodId);
		model.addAttribute("deliveryTeamMembers",
				memberRepository.findByTeam_NameAndEnabledTrueOrderByNameAsc("배송팀"));
		model.addAttribute("companyOptions", List.of());
		model.addAttribute("companyMemberOptions", List.of());
		model.addAttribute("companyDeliveryAddressOptions", List.of());
		model.addAttribute("companyOrdererInfoOptions", List.of());

		model.addAttribute("keyword", finalKeyword != null ? finalKeyword : "");
        model.addAttribute("keywordFields", keywordFields);
        model.addAttribute("keywordMatch", keywordMatch);
        model.addAttribute("pendingViewerChanges", orderChangeAuditService.getPendingViewerChangeOrderIds(currentOrderIds, principal != null ? v2Identity.member(principal) : null));

		model.addAttribute("orderIdFrom", finalOrderIdFrom != null ? String.valueOf(finalOrderIdFrom) : "");
		model.addAttribute("orderIdTo", finalOrderIdTo != null ? String.valueOf(finalOrderIdTo) : "");
		// 기존 orderId 단건 URL과 범위 미지원 외부 다운로드 링크 호환용입니다.
		model.addAttribute("orderId", java.util.Objects.equals(finalOrderIdFrom, finalOrderIdTo)
				? (finalOrderIdFrom != null ? String.valueOf(finalOrderIdFrom) : "")
				: "");
		model.addAttribute("productName", finalProductName != null ? finalProductName : "");
		model.addAttribute("dateCriteria", finalDateCriteria);

		model.addAttribute("startDate", range.getStartDateStr());
		model.addAttribute("endDate", range.getEndDateStr());
		model.addAttribute("startDateStr", range.getStartDateStr());
		model.addAttribute("endDateStr", range.getEndDateStr());
		model.addAttribute("dateRangeMode",
				"range".equals(dateMode) || (dateMode == null && (StringUtils.hasText(range.getStartDateStr()) || StringUtils.hasText(range.getEndDateStr()))
                        && !(StringUtils.hasText(range.getStartDateStr()) && range.getStartDateStr().equals(range.getEndDateStr()))));

		model.addAttribute("productCategoryId", (productCategoryId == null) ? "all" : productCategoryId);
		model.addAttribute("orderStatus", (orderStatus == null) ? OrderStatus.REQUESTED.name() : orderStatus);
		model.addAttribute("standard", (standard == null) ? "all" : standard);

		String normalizedSortState = serializeNonStandardTaskListSortState(activeSortCriteria);
		Map<String, String> activeSortDirections = activeSortCriteria.stream()
				.collect(Collectors.toMap(
						NonStandardTaskListSortCriterion::field,
						NonStandardTaskListSortCriterion::direction,
						(left, right) -> right,
						LinkedHashMap::new
				));

		/*
		 * sortField/sortDir는 기존 엑셀 및 다른 링크 호환을 위해 첫 번째 정렬값만 유지합니다.
		 * 실제 목록 정렬 상태는 sortState가 전체를 관리합니다.
		 */
		String firstSortField = activeSortCriteria.isEmpty() ? "" : activeSortCriteria.get(0).field();
		String firstSortDir = activeSortCriteria.isEmpty() ? "" : activeSortCriteria.get(0).direction();

		model.addAttribute("sortState", normalizedSortState);
		model.addAttribute("activeSortDirections", activeSortDirections);
		model.addAttribute("sortField", firstSortField);
		model.addAttribute("sortDir", firstSortDir);
		model.addAttribute("currentListUrl", buildCurrentRequestUrl(request));
		model.addAttribute("pageSize", orders.getSize());

		return "administration/v2/management/order/nonStandard/taskList";
	}

	/**
	 * 관리자/관리팀 공용 읽기 전용 일괄 목록입니다. 20건 단위로만 반환하며 변경 API나
	 * 관리자 요청 동작을 노출하지 않습니다.
	 */
	@GetMapping("/nonStandardTaskList/readonly-list-fragment")
	public String nonStandardTaskListReadonlyFragment(
			@AuthenticationPrincipal PrincipalDetails principal,
			@RequestParam(required = false, defaultValue = "") String keyword,
            @RequestParam(required = false) String keywordFields,
            @RequestParam(required = false) String keywordMatch,
            @RequestParam(required = false) Long deliveryMethodId,
			@RequestParam(required = false) String orderIdFrom,
			@RequestParam(required = false) String orderIdTo,
			@RequestParam(required = false) String orderId,
			@RequestParam(required = false) String productName,
			@RequestParam(required = false, defaultValue = "all") String dateCriteria,
			@RequestParam(required = false) String startDate,
			@RequestParam(required = false) String endDate,
			@RequestParam(required = false, defaultValue = "all") String productCategoryId,
			@RequestParam(required = false, defaultValue = "all") String orderStatus,
			@RequestParam(required = false, defaultValue = "all") String standard,
			@RequestParam(required = false) String sortState,
			@RequestParam(required = false) String sortField,
			@RequestParam(required = false) String sortDir,
			@RequestParam(required = false, defaultValue = "0") int modalPage,
			Model model
	) {
		if (principal == null || v2Identity.member(principal) == null
				|| (v2Identity.member(principal).getRole() != MemberRole.ADMIN
						&& v2Identity.member(principal).getRole() != MemberRole.MANAGEMENT)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "관리자 또는 관리팀 권한이 필요합니다.");
		}

		String finalDateCriteria = normalizeDateCriteria(dateCriteria);
		DateRange range = buildDateRangeForCriteria(finalDateCriteria, startDate, endDate);
		Boolean standardBool = parseStandardOrNull(standard);
		boolean mirrorCuttingOnly = isManagementMirrorCuttingFilter(productCategoryId);
		Long categoryId = mirrorCuttingOnly ? null : resolveManagementRealProductCategoryId(productCategoryId);
		OrderStatus statusEnum = parseOrderStatusOrNullWithDefault(orderStatus, OrderStatus.REQUESTED);
		OrderIdRangeFilter orderIdRange = resolveOrderIdRange(orderIdFrom, orderIdTo, orderId);
		List<NonStandardTaskListSortCriterion> activeSortCriteria =
				resolveNonStandardTaskListSortCriteria(sortState, sortField, sortDir);

		Pageable modalPageable = PageRequest.of(
				Math.max(modalPage, 0),
				20,
				buildNonStandardTaskListSort(activeSortCriteria)
		);

		Page<Order> result = orderRepository.findFilteredOrdersWithOrderIdRangeAndProductName(
				normalizeNullableSearchText(keyword),
				orderIdRange.from(),
				orderIdRange.to(),
				normalizeNullableSearchText(productName),
				finalDateCriteria,
				range.getStart(),
				range.getEnd(),
				categoryId,
				mirrorCuttingOnly,
				statusEnum,
				standardBool,
                keywordFields, keywordMatch, deliveryMethodId,
				modalPageable
		);

		List<Order> readonlyOrders = result.getContent();
        nonStandardTaskListViewService.preload(readonlyOrders);
		List<Long> readonlyOrderIds = readonlyOrders.stream()
				.map(Order::getId)
				.filter(Objects::nonNull)
				.toList();
		List<OrderImage> readonlyImages = new ArrayList<>();
		if (!readonlyOrderIds.isEmpty()) {
			readonlyImages.addAll(
					orderImageRepository.findByOrder_IdInAndTypeIgnoreCase(readonlyOrderIds, "CUSTOMER")
			);
			readonlyImages.addAll(
					orderImageRepository.findByOrder_IdInAndTypeIgnoreCase(readonlyOrderIds, "MANAGEMENT")
			);
			readonlyImages.sort(Comparator.comparing(
					OrderImage::getId,
					Comparator.nullsLast(Comparator.naturalOrder())
			));
		}
		Map<Long, List<NonStandardTaskListOrderImageDto>> readonlyImageMap = readonlyImages.stream()
				.filter(image -> image != null && image.getOrder() != null && image.getOrder().getId() != null)
				.collect(Collectors.groupingBy(
						image -> image.getOrder().getId(),
						LinkedHashMap::new,
						Collectors.mapping(this::toNonStandardTaskListOrderImageDto, Collectors.toList())
				));
		Map<Long, List<NonStandardTaskListOrderImageDto>> readonlyAdminImageMap = readonlyImages.stream()
				.filter(image -> image != null && "MANAGEMENT".equalsIgnoreCase(image.getType()))
				.filter(image -> image.getOrder() != null && image.getOrder().getId() != null)
				.collect(Collectors.groupingBy(
						image -> image.getOrder().getId(),
						LinkedHashMap::new,
						Collectors.mapping(this::toNonStandardTaskListOrderImageDto, Collectors.toList())
				));
		List<NonStandardTaskListOrderRowDto> readonlyRows = readonlyOrders.stream()
				.map(order -> nonStandardTaskListViewService.toRow(
						order,
						readonlyAdminImageMap.getOrDefault(order.getId(), List.of()),
						readonlyImageMap.getOrDefault(order.getId(), List.of())
				))
				.toList();

		model.addAttribute("readonlyListRows", readonlyRows);
		model.addAttribute("readonlyListHasNext", result.hasNext());
		model.addAttribute("readonlyListPage", result.getNumber());
		return "administration/v2/management/order/nonStandard/taskList :: readonlyListRows";
	}

	private NonStandardTaskListOrderImageDto toNonStandardTaskListOrderImageDto(OrderImage image) {
		return NonStandardTaskListOrderImageDto.builder()
				.id(image.getId())
				.type(image.getType())
				.filename(image.getFilename())
				.url(image.getUrl())
				.build();
	}

	@GetMapping("/nonStandardTaskList/order-detail-fragment/{orderId}")
	public String nonStandardTaskListOrderDetailFragment(@PathVariable Long orderId,
			@RequestParam(value = "returnUrl", required = false) String returnUrl, Model model) {
		Order order = orderRepository.findById(orderId)
				.orElseThrow(() -> new IllegalArgumentException("존재하지 않는 오더입니다. orderId=" + orderId));

		Map<Long, List<NonStandardTaskListOrderImageDto>> adminImageMap = orderImageRepository
				.findByOrder_IdInAndTypeIgnoreCase(List.of(orderId), "MANAGEMENT").stream()
				.collect(Collectors.groupingBy(image -> image.getOrder().getId(),
						Collectors.mapping(image -> NonStandardTaskListOrderImageDto.builder().id(image.getId())
								.type(image.getType()).filename(image.getFilename()).url(image.getUrl()).build(),
								Collectors.toList())));

		NonStandardTaskListOrderRowDto row = nonStandardTaskListViewService.toRow(order,
				adminImageMap.getOrDefault(orderId, List.of()));

		Long selectedCompanyId = resolveOrderCompanyId(order);

		/*
		 * 회사 select는 대리점 변경 가능성이 있으므로 전체 목록을 내려줍니다. 단, 여기서는 대표회원/멤버/배송지/주문자 전체 조회를 하지
		 * 않습니다.
		 */
		List<Company> companies = companyRepository.findAll();

		model.addAttribute("row", row);
		model.addAttribute("orderStatuses", OrderStatus.values());
		model.addAttribute("deliveryMethods", deliveryMethodRepository.findAll());
		model.addAttribute("deliveryTeamMembers",
				memberRepository.findByTeam_NameAndEnabledTrueOrderByNameAsc("배송팀"));
		model.addAttribute("productionTeamCategories", buildManagementProductCategoryOptions());

		/*
		 * 속도 개선 핵심: - 회사 select용 전체 회사 목록만 가볍게 제공 - 현재 오더의 회사에 해당하는 멤버/배송지/주문자만 초기 제공 -
		 * 다른 대리점 선택 시 company-options AJAX로 새로 가져옴
		 */
		model.addAttribute("companyOptions", buildOrderListCompanyOptionsFast(companies));
		model.addAttribute("companyMemberOptions", buildOrderListCompanyMemberOptionsByCompanyId(selectedCompanyId));
		model.addAttribute("companyDeliveryAddressOptions",
				buildOrderListCompanyDeliveryAddressOptionsByCompanyId(selectedCompanyId));
		model.addAttribute("companyOrdererInfoOptions",
				buildOrderListCompanyOrdererInfoOptionsByCompanyId(selectedCompanyId));

		model.addAttribute("currentListUrl",
				isSafeNonStandardTaskListReturnUrl(returnUrl) ? returnUrl.trim() : "/management/v2/nonStandardTaskList");
        model.addAttribute("receipt", records.receipt(order));
        model.addAttribute("linkedBill",records.hasBill(orderId));
        model.addAttribute("v2Attachments",answerFiles.attached(orderId));
        model.addAttribute("originalOrderVersion", order.getTask() == null ? null : V2OrderUpdateService.transferEditVersion(order));
        model.addAttribute("orderChangeHistory", orderChangeAuditService.getOrderHistory(orderId, 50));
        model.addAttribute("productionMemberCheckStates",
                orderChangeAuditService.getMemberCheckStates(orderId, OrderWorkArea.PRODUCTION));

		return "administration/v2/management/order/nonStandard/taskListOrderDetailFragment :: orderDetailRow";
	}

	/*
	 * 대리점 변경 AJAX 넓게보기 안에서 대리점을 바꿨을 때, 새 대리점의 신청자/등록 배송지/주문자/기본주소를 다시 내려줍니다.
	 */
	@GetMapping("/nonStandardTaskList/company-options/{companyId}")
	@ResponseBody
	public ResponseEntity<NonStandardTaskListCompanyOptionsResponse> nonStandardTaskListCompanyOptions(
			@PathVariable Long companyId) {
		Company company = companyRepository.findById(companyId)
				.orElseThrow(() -> new IllegalArgumentException("존재하지 않는 대리점입니다. companyId=" + companyId));

		NonStandardTaskListCompanyOptionsResponse response = new NonStandardTaskListCompanyOptionsResponse(true,
				buildOrderListCompanyOption(company), buildOrderListCompanyMemberOptionsByCompanyId(companyId),
				buildOrderListCompanyDeliveryAddressOptionsByCompanyId(companyId),
				buildOrderListCompanyOrdererInfoOptionsByCompanyId(companyId));

		return ResponseEntity.ok(response);
	}

	@PostMapping("/nonStandardTaskList/bulk-confirm")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> nonStandardTaskListBulkConfirm(
			@RequestBody NonStandardTaskBulkConfirmRequest request,
            Authentication authentication) {
		try {
			if (request == null || request.orders() == null || request.orders().isEmpty()) {
				throw new IllegalArgumentException("컨펌 처리할 오더를 하나 이상 선택해 주세요.");
			}

			List<Long> orderIds = new ArrayList<>();
			LinkedHashMap<Long, Long> deliveryHandlerIdByOrderId = new LinkedHashMap<>();

			for (NonStandardTaskBulkConfirmOrderRequest orderRequest : request.orders()) {
				if (orderRequest == null || orderRequest.orderId() == null || orderRequest.orderId() <= 0) {
					throw new IllegalArgumentException("올바르지 않은 오더 ID가 포함되어 있습니다.");
				}

				if (deliveryHandlerIdByOrderId.containsKey(orderRequest.orderId())) {
					throw new IllegalArgumentException(
							orderRequest.orderId() + "번 오더가 일괄 컨펌 요청에 중복 포함되어 있습니다.");
				}

				orderIds.add(orderRequest.orderId());
				deliveryHandlerIdByOrderId.put(
						orderRequest.orderId(),
						orderRequest.deliveryHandlerId() != null && orderRequest.deliveryHandlerId() > 0
								? orderRequest.deliveryHandlerId()
								: null
				);
			}

            String actorUsername = resolveAuthenticatedUsername(authentication);
            String actorDisplayName = actorUsername;
            Long actorMemberId = null;

            if (authentication != null && authentication.getPrincipal() instanceof PrincipalDetails principalDetails
                    && v2Identity.member(principalDetails) != null) {
                Member actor = v2Identity.member(principalDetails);
                actorMemberId = actor.getId();
                if (actor.getName() != null && !actor.getName().isBlank()) {
                    actorDisplayName = actor.getName().trim();
                }
            }

			int updatedCount = orderStatusService.bulkConfirmRequestedOrders(
					orderIds,
					deliveryHandlerIdByOrderId,
                    actorUsername,
                    actorDisplayName,
                    actorMemberId
			);

			Map<String, Object> response = new LinkedHashMap<>();
			response.put("success", true);
			response.put("updatedCount", updatedCount);
			response.put("message", updatedCount + "건을 승인 완료로 변경했습니다.");
			return ResponseEntity.ok(response);

		} catch (IllegalArgumentException | IllegalStateException e) {
			Map<String, Object> response = new LinkedHashMap<>();
			response.put("success", false);
			response.put("message", e.getMessage());
			return ResponseEntity.badRequest().body(response);
		}
	}

	@GetMapping("/nonStandardTaskList/bulk-fragment")
	public String nonStandardTaskListBulkFragment(@RequestParam(required = false, defaultValue = "") String keyword,
            @RequestParam(required = false) String keywordFields,
            @RequestParam(required = false) String keywordMatch,
            @RequestParam(required = false) Long deliveryMethodId,
			@RequestParam(required = false) String orderIdFrom,
			@RequestParam(required = false) String orderIdTo,
			@RequestParam(required = false) String orderId,
			@RequestParam(required = false) String productName,
			@RequestParam(required = false, defaultValue = "all") String dateCriteria,
			@RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate,
			@RequestParam(required = false, defaultValue = "all") String productCategoryId,
			@RequestParam(required = false, defaultValue = "all") String orderStatus,
			@RequestParam(required = false, defaultValue = "all") String standard,
			@RequestParam(required = false) String sortState,
			@RequestParam(required = false) String sortField,
			@RequestParam(required = false) String sortDir,
			@PageableDefault(size = 100) Pageable pageable, Model model) {
		String finalDateCriteria = normalizeDateCriteria(dateCriteria);

		DateRange range = buildDateRangeForCriteria(finalDateCriteria, startDate, endDate);

		Boolean standardBool = parseStandardOrNull(standard);
		boolean mirrorCuttingOnly = isManagementMirrorCuttingFilter(productCategoryId);
		Long categoryId = mirrorCuttingOnly ? null : resolveManagementRealProductCategoryId(productCategoryId);
		OrderStatus statusEnum = parseOrderStatusOrNullWithDefault(orderStatus, OrderStatus.REQUESTED);
		OrderIdRangeFilter orderIdRange = resolveOrderIdRange(orderIdFrom, orderIdTo, orderId);
		Long finalOrderIdFrom = orderIdRange.from();
		Long finalOrderIdTo = orderIdRange.to();
		String finalProductName = normalizeNullableSearchText(productName);
		String finalKeyword = normalizeNullableSearchText(keyword);

		/*
		 * 일괄보기 역시 메인 목록과 완전히 동일한 page/size/정렬을 사용합니다.
		 * 검색조건 전체를 List로 다시 조회하면 최초 화면에서 수천~수만 건이 한 번에 렌더링될 수 있으므로,
		 * 현재 페이지에 실제 표시되는 주문만 DTO로 변환합니다.
		 */
		List<NonStandardTaskListSortCriterion> activeSortCriteria =
				resolveNonStandardTaskListSortCriteria(sortState, sortField, sortDir);
		Sort resolvedSort = buildNonStandardTaskListSort(activeSortCriteria);

		Pageable sortedPageable = PageRequest.of(
				Math.max(pageable.getPageNumber(), 0),
				pageable.getPageSize(),
				resolvedSort
		);

		Page<Order> bulkOrderPage = orderRepository.findFilteredOrdersWithOrderIdRangeAndProductName(
				finalKeyword,
				finalOrderIdFrom,
				finalOrderIdTo,
				finalProductName,
				finalDateCriteria,
				range.getStart(),
				range.getEnd(),
				categoryId,
				mirrorCuttingOnly,
				statusEnum,
				standardBool,
                keywordFields, keywordMatch, deliveryMethodId,
				sortedPageable
		);

		List<Order> bulkOrders = bulkOrderPage.getContent();
		List<NonStandardTaskListOrderRowDto> bulkOrderRows = nonStandardTaskListViewService.toBulkRows(bulkOrders);

		model.addAttribute("bulkOrderRows", bulkOrderRows);
		List<Long> bulkOrderIds = bulkOrders.stream().map(Order::getId).filter(java.util.Objects::nonNull).toList();
		model.addAttribute("latestOrderChangeMap", orderChangeAuditService.getLatestChangeMap(bulkOrderIds));
		model.addAttribute("productionCheckAggregateMap",
				orderChangeAuditService.getCheckAggregateMap(bulkOrderIds, OrderWorkArea.PRODUCTION));

		return "administration/v2/management/order/nonStandard/taskList :: bulkOrderCards";
	}

    @GetMapping("/nonStandardTaskList/pending-changes")
    @ResponseBody
    public java.util.Set<Long> pendingManagementChanges(
            @RequestParam java.util.List<Long> orderIds,
            @AuthenticationPrincipal PrincipalDetails principal) {
        if (principal == null || v2Identity.member(principal) == null ||
                (v2Identity.member(principal).getRole() != MemberRole.ADMIN && v2Identity.member(principal).getRole() != MemberRole.MANAGEMENT))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "관리 권한이 필요합니다.");
        if (orderIds.size() > 500) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "한 번에 500건까지 조회할 수 있습니다.");
        return orderChangeAuditService.getPendingViewerChangeOrderIds(orderIds, v2Identity.member(principal));
    }

	private Long resolveOrderCompanyId(Order order) {
		if (order == null || order.getTask() == null || order.getTask().getRequestedBy() == null) {
			return null;
		}

		Company company = order.getTask().getRequestedBy().getCompany();
		return company != null ? company.getId() : null;
	}

	private NonStandardTaskListCompanyOptionDto buildOrderListCompanyOption(Company company) {
		if (company == null) {
			return null;
		}

		String representativeName = memberRepository
				.findTransferRepresentative(company.getId(), MemberRole.CUSTOMER_REPRESENTATIVE, PageRequest.of(0, 1))
				.stream().findFirst().map(Member::getName).orElse("");

		return NonStandardTaskListCompanyOptionDto.builder().companyId(company.getId())
				.companyName(orderListText(company.getCompanyName()))
				.representativeName(orderListText(representativeName)).zipCode(orderListText(company.getZipCode()))
				.doName(orderListText(company.getDoName())).siName(orderListText(company.getSiName()))
				.guName(orderListText(company.getGuName())).roadAddress(orderListText(company.getRoadAddress()))
				.detailAddress(orderListText(company.getDetailAddress()))
				.fullAddress(buildOrderListFullAddress(company.getZipCode(), company.getDoName(), company.getSiName(),
						company.getGuName(), company.getRoadAddress(), company.getDetailAddress()))
				.build();
	}

	private List<NonStandardTaskListCompanyOptionDto> buildOrderListCompanyOptionsFast(List<Company> companies) {
		if (companies == null || companies.isEmpty()) {
			return List.of();
		}

		return companies.stream()
				.map(company -> NonStandardTaskListCompanyOptionDto.builder().companyId(company.getId())
						.companyName(orderListText(company.getCompanyName())).representativeName("")
						.zipCode(orderListText(company.getZipCode())).doName(orderListText(company.getDoName()))
						.siName(orderListText(company.getSiName())).guName(orderListText(company.getGuName()))
						.roadAddress(orderListText(company.getRoadAddress()))
						.detailAddress(orderListText(company.getDetailAddress()))
						.fullAddress(buildOrderListFullAddress(company.getZipCode(), company.getDoName(),
								company.getSiName(), company.getGuName(), company.getRoadAddress(),
								company.getDetailAddress()))
						.build())
				.toList();
	}

	private List<NonStandardTaskListCompanyMemberOptionDto> buildOrderListCompanyMemberOptionsByCompanyId(
			Long companyId) {
		if (companyId == null) {
			return List.of();
		}

		return memberRepository.findByCompany_Id(companyId).stream()
				.map(member -> new NonStandardTaskListCompanyMemberOptionDto(companyId, member.getId(),
						orderListText(member.getName())))
				.toList();
	}

	private List<NonStandardTaskListCompanyDeliveryAddressOptionDto> buildOrderListCompanyDeliveryAddressOptionsByCompanyId(
			Long companyId) {
		if (companyId == null) {
			return List.of();
		}

		return companyDeliveryAddressRepository.findByCompany_IdOrderByIdAsc(companyId).stream()
				.map(address -> new NonStandardTaskListCompanyDeliveryAddressOptionDto(companyId, address.getId(),
						orderListText(address.getZipCode()), orderListText(address.getDoName()),
						orderListText(address.getSiName()), orderListText(address.getGuName()),
						orderListText(address.getRoadAddress()), orderListText(address.getDetailAddress()),
						buildOrderListFullAddress(address)))
				.toList();
	}

	private List<NonStandardTaskListCompanyOrdererInfoOptionDto> buildOrderListCompanyOrdererInfoOptionsByCompanyId(
			Long companyId) {
		if (companyId == null) {
			return List.of();
		}

		return companyOrdererInfoRepository.findByCompany_IdOrderByIdAsc(companyId).stream()
				.map(ordererInfo -> new NonStandardTaskListCompanyOrdererInfoOptionDto(companyId, ordererInfo.getId(),
						orderListText(ordererInfo.getOrdererName()), orderListText(ordererInfo.getPhone())))
				.toList();
	}

	private String buildOrderListFullAddress(String zipCode, String doName, String siName, String guName,
			String roadAddress, String detailAddress) {
		return DeliveryAddressNormalizationUtil
				.build(zipCode, doName, siName, guName, roadAddress, detailAddress)
				.display();
	}

	private String buildOrderListFullAddress(CompanyDeliveryAddress address) {
		if (address == null) {
			return "";
		}

		return buildOrderListFullAddress(address.getZipCode(), address.getDoName(), address.getSiName(),
				address.getGuName(), address.getRoadAddress(), address.getDetailAddress());
	}

	private String orderListText(String value) {
		return value == null ? "" : value;
	}

	private String orderListWrapIfNotBlank(String value, String prefix, String suffix) {
		if (value == null || value.isBlank()) {
			return null;
		}

		return prefix + value + suffix;
	}

	private String orderListJoinNonBlank(String delimiter, String... values) {
		if (values == null) {
			return "";
		}

		return java.util.Arrays.stream(values).filter(value -> value != null && !value.isBlank())
				.collect(Collectors.joining(delimiter));
	}

	private String buildCurrentRequestUrl(HttpServletRequest request) {
		String queryString = request.getQueryString();

		if (queryString == null || queryString.isBlank()) {
			return request.getRequestURI();
		}

		return request.getRequestURI() + "?" + queryString;
	}


	private record NonStandardTaskListSortCriterion(String field, String direction) {
	}

	private List<NonStandardTaskListSortCriterion> resolveNonStandardTaskListSortCriteria(
			String sortState,
			String legacySortField,
			String legacySortDir
	) {
		LinkedHashMap<String, String> resolved = new LinkedHashMap<>();

		if (sortState != null && !sortState.isBlank()) {
			String[] tokens = sortState.split("\\|");

			for (String token : tokens) {
				if (token == null || token.isBlank()) {
					continue;
				}

				String[] parts = token.trim().split(":", 2);
				if (parts.length != 2) {
					continue;
				}

				String field = parts[0].trim();
				String direction = normalizeNonStandardTaskListSortDirection(parts[1]);

				if (mapSortFieldToProperty(field) == null || direction == null) {
					continue;
				}

				/*
				 * 같은 필드가 중복 전달되면 최초 우선순위 위치는 유지하고 방향만 최신 값으로 갱신합니다.
				 */
				resolved.put(field, direction);

				if (resolved.size() >= 7) {
					break;
				}
			}
		}

		/*
		 * 기존 sortField/sortDir URL도 깨지지 않도록 단일 정렬로 호환합니다.
		 * sortState가 있으면 sortState가 우선입니다.
		 */
		if (resolved.isEmpty()) {
			String legacyDirection = normalizeNonStandardTaskListSortDirection(legacySortDir);

			if (mapSortFieldToProperty(legacySortField) != null && legacyDirection != null) {
				resolved.put(legacySortField.trim(), legacyDirection);
			}
		}

		List<NonStandardTaskListSortCriterion> criteria = new ArrayList<>();
		resolved.forEach((field, direction) ->
				criteria.add(new NonStandardTaskListSortCriterion(field, direction))
		);
		return criteria;
	}

	private String normalizeNonStandardTaskListSortDirection(String direction) {
		if (direction == null || direction.isBlank()) {
			return null;
		}

		String normalized = direction.trim().toLowerCase(Locale.ROOT);
		return "asc".equals(normalized) || "desc".equals(normalized) ? normalized : null;
	}

	private Sort buildNonStandardTaskListSort(List<NonStandardTaskListSortCriterion> criteria) {
		/*
		 * 사용자 정렬이 없는 상태도 DB 반환 순서가 흔들리지 않도록 최근 발주순을 내부 기본 정렬로 사용합니다.
		 * 이 기본 정렬은 화면의 활성 화살표로 표시하지 않습니다.
		 */
		if (criteria == null || criteria.isEmpty()) {
			return Sort.by(Sort.Direction.DESC, "createdAt")
					.and(Sort.by(Sort.Direction.DESC, "id"));
		}

		Sort result = Sort.unsorted();

		for (NonStandardTaskListSortCriterion criterion : criteria) {
			String property = mapSortFieldToProperty(criterion.field());
			if (property == null) {
				continue;
			}

			Sort.Direction direction = "asc".equals(criterion.direction())
					? Sort.Direction.ASC
					: Sort.Direction.DESC;

			result = result.and(Sort.by(direction, property));
		}

		if (result.isUnsorted()) {
			return Sort.by(Sort.Direction.DESC, "createdAt")
					.and(Sort.by(Sort.Direction.DESC, "id"));
		}

		return result.and(Sort.by(Sort.Direction.DESC, "id"));
	}

	private String serializeNonStandardTaskListSortState(
			List<NonStandardTaskListSortCriterion> criteria
	) {
		if (criteria == null || criteria.isEmpty()) {
			return "";
		}

		return criteria.stream()
				.map(criterion -> criterion.field() + ":" + criterion.direction())
				.collect(Collectors.joining("|"));
	}

	private String mapSortFieldToProperty(String sortField) {
		if (sortField == null || sortField.isBlank()) {
			return null;
		}

		return switch (sortField) {
		case "orderId" -> "id";
		case "agencyName" -> "task.requestedBy.company.companyName";
		case "requesterName" -> "task.requestedBy.name";
		case "productCategoryName" -> "productCategory.name";
		case "standard" -> "standard";
		case "orderDate" -> "createdAt";
		case "preferredDeliveryDate" -> "preferredDeliveryDate";
		case "status" -> "status";
		case "companyName" -> "task.requestedBy.company.companyName";
		default -> null;
		};
	}

	@GetMapping("/nonStandardOrder/print")
	public String printNonStandardOrderList(
			@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String keywordFields,
            @RequestParam(required = false) String keywordMatch,
            @RequestParam(required = false) Long deliveryMethodId,
			@RequestParam(required = false) String orderIdFrom,
			@RequestParam(required = false) String orderIdTo,
			@RequestParam(required = false) String orderId,
			@RequestParam(required = false) String productName,
			@RequestParam(required = false) String dateCriteria,
			@RequestParam(required = false) String startDate,
			@RequestParam(required = false) String endDate,
			@RequestParam(required = false) String orderStatus,
			@RequestParam(required = false) String productCategoryId,
			@RequestParam(required = false) String standard,
			@RequestParam(required = false) String sortState,
			@RequestParam(required = false) String sortField,
			@RequestParam(required = false) String sortDir,
			Model model
	) {
		String finalDateCriteria = normalizeDateCriteria(dateCriteria);
		DateRange range = buildDateRangeForCriteria(finalDateCriteria, startDate, endDate);
		boolean mirrorCuttingOnly = isManagementMirrorCuttingFilter(productCategoryId);
		Long categoryId = mirrorCuttingOnly ? null : resolveManagementRealProductCategoryId(productCategoryId);
		OrderStatus status = parseOrderStatusOrNullWithDefault(orderStatus, null);
		Boolean standardBool = parseStandardOrNull(standard);
		OrderIdRangeFilter orderIdRange = resolveOrderIdRange(orderIdFrom, orderIdTo, orderId);
		Long finalOrderIdFrom = orderIdRange.from();
		Long finalOrderIdTo = orderIdRange.to();
		String finalProductName = normalizeNullableSearchText(productName);
		String finalKeyword = normalizeNullableSearchText(keyword);

		List<Order> orderList = orderRepository.findFilteredOrdersForExcelWithOrderIdRangeAndProductName(
				finalKeyword,
				finalOrderIdFrom,
				finalOrderIdTo,
				finalProductName,
				finalDateCriteria,
				range.getStart(),
				range.getEnd(),
				categoryId,
				mirrorCuttingOnly,
				status,
				standardBool,
                keywordFields, keywordMatch, deliveryMethodId
		);

		List<NonStandardTaskListSortCriterion> sortCriteria =
				resolveNonStandardTaskListSortCriteria(sortState, sortField, sortDir);
		List<Order> sortedOrders = sortNonStandardTaskListOutputOrders(orderList, sortCriteria);

		model.addAttribute("rows", nonStandardTaskListViewService.toBulkRows(sortedOrders));
		model.addAttribute("filters", buildNonStandardTaskListFilterItems(
				finalKeyword,
				finalOrderIdFrom,
				finalOrderIdTo,
				finalProductName,
				finalDateCriteria,
				range,
				categoryId,
				mirrorCuttingOnly,
				status,
				standardBool
		));
		model.addAttribute("productNameKeyword", finalProductName != null ? finalProductName : "");
		model.addAttribute("generatedAt", LocalDateTime.now());

		return "administration/v2/management/order/nonStandard/taskListPrint";
	}

	@GetMapping("/nonStandardOrder/excel")
	public void downloadNonStandardOrderExcel(
			@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String keywordFields,
            @RequestParam(required = false) String keywordMatch,
            @RequestParam(required = false) Long deliveryMethodId,
			@RequestParam(required = false) String orderIdFrom,
			@RequestParam(required = false) String orderIdTo,
			@RequestParam(required = false) String orderId,
			@RequestParam(required = false) String productName,
			@RequestParam(required = false) String dateCriteria,
			@RequestParam(required = false) String startDate,
			@RequestParam(required = false) String endDate,
			@RequestParam(required = false) String orderStatus,
			@RequestParam(required = false) String productCategoryId,
			@RequestParam(required = false) String standard,
			@RequestParam(required = false) String sortState,
			@RequestParam(required = false) String sortField,
			@RequestParam(required = false) String sortDir,
			HttpServletResponse response
	) throws IOException {

		String finalDateCriteria = normalizeDateCriteria(dateCriteria);
		DateRange range = buildDateRangeForCriteria(finalDateCriteria, startDate, endDate);
		boolean mirrorCuttingOnly = isManagementMirrorCuttingFilter(productCategoryId);
		Long categoryId = mirrorCuttingOnly ? null : resolveManagementRealProductCategoryId(productCategoryId);
		OrderStatus status = parseOrderStatusOrNullWithDefault(orderStatus, null);
		Boolean standardBool = parseStandardOrNull(standard);
		OrderIdRangeFilter orderIdRange = resolveOrderIdRange(orderIdFrom, orderIdTo, orderId);
		Long finalOrderIdFrom = orderIdRange.from();
		Long finalOrderIdTo = orderIdRange.to();
		String finalProductName = normalizeNullableSearchText(productName);
		String finalKeyword = normalizeNullableSearchText(keyword);

		List<Order> orderList = orderRepository.findFilteredOrdersForExcelWithOrderIdRangeAndProductName(
				finalKeyword,
				finalOrderIdFrom,
				finalOrderIdTo,
				finalProductName,
				finalDateCriteria,
				range.getStart(),
				range.getEnd(),
				categoryId,
				mirrorCuttingOnly,
				status,
				standardBool,
                keywordFields, keywordMatch, deliveryMethodId
		);

		List<NonStandardTaskListSortCriterion> sortCriteria =
				resolveNonStandardTaskListSortCriteria(sortState, sortField, sortDir);
		orderList = sortNonStandardTaskListOutputOrders(orderList, sortCriteria);

		List<NonStandardTaskListFilterItem> filters = buildNonStandardTaskListFilterItems(
				finalKeyword,
				finalOrderIdFrom,
				finalOrderIdTo,
				finalProductName,
				finalDateCriteria,
				range,
				categoryId,
				mirrorCuttingOnly,
				status,
				standardBool
		);

		response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
		response.setHeader("Content-Disposition", "attachment; filename=non_standard_orders.xlsx");

		try (Workbook workbook = new XSSFWorkbook()) {
			Sheet sheet = workbook.createSheet("비규격발주");

			Font titleFont = workbook.createFont();
			titleFont.setBold(true);
			titleFont.setFontHeightInPoints((short) 14);

			Font boldFont = workbook.createFont();
			boldFont.setBold(true);

			CellStyle titleStyle = workbook.createCellStyle();
			titleStyle.setFont(titleFont);
			titleStyle.setAlignment(HorizontalAlignment.CENTER);
			titleStyle.setVerticalAlignment(VerticalAlignment.CENTER);

			CellStyle filterStyle = workbook.createCellStyle();
			filterStyle.setWrapText(true);
			filterStyle.setVerticalAlignment(VerticalAlignment.CENTER);

			CellStyle headerStyle = workbook.createCellStyle();
			headerStyle.setFont(boldFont);
			headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
			headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
			headerStyle.setAlignment(HorizontalAlignment.CENTER);
			headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
			headerStyle.setBorderTop(BorderStyle.THIN);
			headerStyle.setBorderBottom(BorderStyle.THIN);
			headerStyle.setBorderLeft(BorderStyle.THIN);
			headerStyle.setBorderRight(BorderStyle.THIN);

			CellStyle borderedStyle = workbook.createCellStyle();
			borderedStyle.setVerticalAlignment(VerticalAlignment.CENTER);
			borderedStyle.setBorderTop(BorderStyle.THIN);
			borderedStyle.setBorderBottom(BorderStyle.THIN);
			borderedStyle.setBorderLeft(BorderStyle.THIN);
			borderedStyle.setBorderRight(BorderStyle.THIN);

			CellStyle wrapStyle = workbook.createCellStyle();
			wrapStyle.cloneStyleFrom(borderedStyle);
			wrapStyle.setWrapText(true);
			wrapStyle.setVerticalAlignment(VerticalAlignment.CENTER);

			String[] headers = { "대리점명", "신청자", "신청일", "배송희망일", "우편번호", "도", "시", "구", "도로명주소", "상세주소", "수량", "제품비용",
					"주문메모", "팀카테고리", "배송수단", "배송담당자", "옵션 정보" };

			Row titleRow = sheet.createRow(0);
			titleRow.setHeightInPoints(24);
			Cell titleCell = titleRow.createCell(0);
			titleCell.setCellValue("관리자 발주관리 조회 결과");
			titleCell.setCellStyle(titleStyle);
			sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, headers.length - 1));

			Row filterRow = sheet.createRow(1);
			filterRow.setHeightInPoints(36);
			Cell filterCell = filterRow.createCell(0);
			filterCell.setCellValue(filters.stream()
					.map(filter -> filter.label() + ": " + filter.value())
					.collect(Collectors.joining(" | ")));
			filterCell.setCellStyle(filterStyle);
			sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, headers.length - 1));

			Row countRow = sheet.createRow(2);
			Cell countCell = countRow.createCell(0);
			countCell.setCellValue("조회 건수: " + orderList.size() + "건");
			countCell.setCellStyle(filterStyle);
			sheet.addMergedRegion(new CellRangeAddress(2, 2, 0, headers.length - 1));

			Row header = sheet.createRow(3);
			header.setHeightInPoints(22);
			for (int i = 0; i < headers.length; i++) {
				Cell cell = header.createCell(i);
				cell.setCellValue(headers[i]);
				cell.setCellStyle(headerStyle);
				sheet.setColumnWidth(i, i == 16 ? 12000 : (i == 8 || i == 9 || i == 12 ? 9000 : 5000));
			}
			sheet.createFreezePane(0, 4);

			int rowIdx = 4;

			for (Order order : orderList) {
				Row row = sheet.createRow(rowIdx++);
				row.setHeightInPoints(60);

				OrderItem item = order.getOrderItem();

				String agencyName = safe(() -> order.getTask().getRequestedBy().getCompany().getCompanyName(), "미지정");
				String requester = safe(() -> order.getTask().getRequestedBy().getName(), "미지정");
				String createdAt = order.getCreatedAt() != null ? order.getCreatedAt().toString() : "";
				String deliveryDate = order.getPreferredDeliveryDate() != null ? order.getPreferredDeliveryDate().toString() : "";
				String zip = defaultIfNull(order.getZipCode());
				String doName = defaultIfNull(order.getDoName());
				String siName = defaultIfNull(order.getSiName());
				String guName = defaultIfNull(order.getGuName());
				String road = defaultIfNull(order.getRoadAddress());
				String detail = defaultIfNull(order.getDetailAddress());
				int quantity = order.getQuantity();
				int productCost = order.getProductCost();
				String comment = defaultIfNull(order.getOrderComment());
				String category = safe(() -> order.getProductCategory().getName(), "미지정");
				String deliveryMethod = safe(() -> order.getDeliveryMethod().getMethodName(), "미지정");
				String handler = safe(() -> order.getAssignedDeliveryHandler().getName(), "미지정");

				row.createCell(0).setCellValue(agencyName);
				row.createCell(1).setCellValue(requester);
				row.createCell(2).setCellValue(createdAt);
				row.createCell(3).setCellValue(deliveryDate);
				row.createCell(4).setCellValue(zip);
				row.createCell(5).setCellValue(doName);
				row.createCell(6).setCellValue(siName);
				row.createCell(7).setCellValue(guName);
				row.createCell(8).setCellValue(road);
				row.createCell(9).setCellValue(detail);
				row.createCell(10).setCellValue(quantity);
				row.createCell(11).setCellValue(productCost);
				row.createCell(12).setCellValue(comment);
				row.createCell(13).setCellValue(category);
				row.createCell(14).setCellValue(deliveryMethod);
				row.createCell(15).setCellValue(handler);

				Cell optionCell = row.createCell(16);
				optionCell.setCellValue(buildOptionsTextNoTrailing(item));
				optionCell.setCellStyle(wrapStyle);

				for (int i = 0; i <= 15; i++) {
					Cell cell = row.getCell(i);
					if (cell != null) {
						cell.setCellStyle(i == 8 || i == 9 || i == 12 ? wrapStyle : borderedStyle);
					}
				}
			}

			workbook.write(response.getOutputStream());
		}
	}


	private List<TeamCategory> buildManagementProductCategoryOptions() {
		return teamCategoryRepository.findByTeamName("생산팀").stream()
				.filter(category -> category != null && category.getName() != null)
				.filter(category -> category.getTeam() != null
						&& Objects.equals(PRODUCTION_TEAM_ID, category.getTeam().getId()))
				.filter(category -> MANAGEMENT_REAL_PRODUCT_CATEGORY_NAMES.contains(category.getName().trim()))
				.sorted(Comparator.comparingInt(category ->
						MANAGEMENT_REAL_PRODUCT_CATEGORY_NAMES.indexOf(category.getName().trim())))
				.toList();
	}

	private boolean isManagementMirrorCuttingFilter(String productCategoryId) {
		if (productCategoryId == null || productCategoryId.isBlank()) {
			return false;
		}
		try {
			return Objects.equals(MANAGEMENT_MIRROR_CUTTING_FILTER_VALUE, Long.valueOf(productCategoryId.trim()));
		} catch (NumberFormatException e) {
			return false;
		}
	}

	private Long resolveManagementRealProductCategoryId(String productCategoryId) {
		Long categoryId = parseLongOrNullAllowAll(productCategoryId);
		if (categoryId == null) {
			return null;
		}

		TeamCategory category = teamCategoryRepository.findById(categoryId)
				.orElseThrow(() -> new IllegalArgumentException("선택한 제품분류를 찾을 수 없습니다."));

		if (category.getTeam() == null
				|| !Objects.equals(PRODUCTION_TEAM_ID, category.getTeam().getId())
				|| category.getName() == null
				|| !MANAGEMENT_REAL_PRODUCT_CATEGORY_NAMES.contains(category.getName().trim())) {
			throw new IllegalArgumentException("관리자 제품분류 필터는 7개 실제 제품 카테고리 또는 재단(거울)만 선택할 수 있습니다.");
		}

		return categoryId;
	}

	private String normalizeNullableSearchText(String value) {
		if (value == null) {
			return null;
		}
		String normalized = value.trim();
		return normalized.isEmpty() ? null : normalized;
	}

	private List<NonStandardTaskListFilterItem> buildNonStandardTaskListFilterItems(
			String keyword,
			Long orderIdFrom,
			Long orderIdTo,
			String productName,
			String dateCriteria,
			DateRange range,
			Long productCategoryId,
			boolean mirrorCuttingOnly,
			OrderStatus status,
			Boolean standard
	) {
		String categoryLabel = mirrorCuttingOnly
				? MANAGEMENT_MIRROR_CUTTING_FILTER_LABEL
				: (productCategoryId == null
						? "전체"
						: teamCategoryRepository.findById(productCategoryId)
								.map(TeamCategory::getName)
								.filter(name -> name != null && !name.isBlank())
								.orElse("ID " + productCategoryId));

		String dateLabel;
		if ("order".equals(dateCriteria)) {
			dateLabel = "발주일 " + buildFilterDateRangeText(range);
		} else if ("delivery".equals(dateCriteria)) {
			dateLabel = "출고일 " + buildFilterDateRangeText(range);
		} else {
			dateLabel = "전체기간";
		}

		return List.of(
				new NonStandardTaskListFilterItem("오더 ID", buildOrderIdRangeText(orderIdFrom, orderIdTo)),
				new NonStandardTaskListFilterItem("제품명", productName != null ? productName : "전체"),
				new NonStandardTaskListFilterItem("키워드", keyword != null ? keyword : "전체"),
				new NonStandardTaskListFilterItem("기간", dateLabel),
				new NonStandardTaskListFilterItem("제품분류", categoryLabel),
				new NonStandardTaskListFilterItem("발주상태", status != null ? status.getLabel() : "전체"),
				new NonStandardTaskListFilterItem("규격 여부",
						standard == null ? "전체" : (standard ? "규격" : "비규격"))
		);
	}

	private String buildFilterDateRangeText(DateRange range) {
		if (range == null) {
			return "전체";
		}
		String start = normalizeNullableSearchText(range.getStartDateStr());
		String end = normalizeNullableSearchText(range.getEndDateStr());
		if (start == null && end == null) {
			return "전체";
		}
		return (start != null ? start : "처음") + " ~ " + (end != null ? end : "현재");
	}

	private List<Order> sortNonStandardTaskListOutputOrders(
			List<Order> orders,
			List<NonStandardTaskListSortCriterion> criteria
	) {
		if (orders == null || orders.isEmpty()) {
			return List.of();
		}

		Comparator<Order> comparator = null;
		if (criteria != null) {
			for (NonStandardTaskListSortCriterion criterion : criteria) {
				Comparator<Order> next = buildNonStandardTaskListOutputComparator(criterion);
				if (next != null) {
					comparator = comparator == null ? next : comparator.thenComparing(next);
				}
			}
		}

		if (comparator == null) {
			comparator = Comparator.comparing(
					Order::getCreatedAt,
					Comparator.nullsLast(Comparator.reverseOrder())
			);
		}

		comparator = comparator.thenComparing(
				Order::getId,
				Comparator.nullsLast(Comparator.reverseOrder())
		);

		return orders.stream().sorted(comparator).toList();
	}

	private Comparator<Order> buildNonStandardTaskListOutputComparator(
			NonStandardTaskListSortCriterion criterion
	) {
		if (criterion == null || criterion.field() == null) {
			return null;
		}

		boolean ascending = "asc".equals(criterion.direction());

		return switch (criterion.field()) {
		case "orderId" -> Comparator.comparing(Order::getId, nullableComparableComparator(ascending));
		case "agencyName" -> Comparator.comparing(this::resolveNonStandardTaskAgencyName,
				nullableComparableComparator(ascending));
		case "productCategoryName" -> Comparator.comparing(this::resolveNonStandardTaskCategoryName,
				nullableComparableComparator(ascending));
		case "standard" -> Comparator.comparing(Order::isStandard,
				nullableComparableComparator(ascending));
		case "orderDate" -> Comparator.comparing(Order::getCreatedAt,
				nullableComparableComparator(ascending));
		case "preferredDeliveryDate" -> Comparator.comparing(Order::getPreferredDeliveryDate,
				nullableComparableComparator(ascending));
		case "status" -> Comparator.comparing(
				order -> order != null && order.getStatus() != null ? order.getStatus().name() : null,
				nullableComparableComparator(ascending)
		);
		default -> null;
		};
	}

	private <T extends Comparable<? super T>> Comparator<T> nullableComparableComparator(boolean ascending) {
		Comparator<T> valueComparator = ascending ? Comparator.naturalOrder() : Comparator.reverseOrder();
		return Comparator.nullsLast(valueComparator);
	}

	private String resolveNonStandardTaskAgencyName(Order order) {
		if (order == null || order.getTask() == null || order.getTask().getRequestedBy() == null
				|| order.getTask().getRequestedBy().getCompany() == null) {
			return null;
		}
		return normalizeNullableSearchText(order.getTask().getRequestedBy().getCompany().getCompanyName());
	}

	private String resolveNonStandardTaskCategoryName(Order order) {
		return order != null && order.getProductCategory() != null
				? normalizeNullableSearchText(order.getProductCategory().getName())
				: null;
	}

	// 1) dateCriteria 정규화 (all/order/delivery만 허용)
	private String normalizeDateCriteria(String dateCriteria) {
		if (dateCriteria == null || dateCriteria.isBlank())
			return "all";
		String v = dateCriteria.trim().toLowerCase();
		if ("order".equals(v) || "delivery".equals(v))
			return v;
		return "all";
	}

	// 2) dateCriteria=all이면 날짜필터 미적용(null/null) 처리
	private DateRange buildDateRangeForCriteria(String dateCriteria, String startDateStr, String endDateStr) {
		String dc = normalizeDateCriteria(dateCriteria);
		if ("all".equals(dc)) {
			// 날짜 입력값은 뷰 유지용으로만 넘기고, 조회는 null/null로 (날짜필터 미적용)
			String s = (startDateStr == null) ? "" : startDateStr.trim();
			String e = (endDateStr == null) ? "" : endDateStr.trim();
			return new DateRange(null, null, s, e);
		}
		// 기존 buildDateRange 재사용 (yyyy-MM-dd)
		return buildDateRange(startDateStr, endDateStr);
	}

	private record OrderIdRangeFilter(Long from, Long to) {
	}

	/**
	 * 오더 ID 검색 범위를 정규화합니다.
	 * 기존 orderId 파라미터만 전달된 URL은 단건 범위(FROM=TO)로 호환합니다.
	 */
	private OrderIdRangeFilter resolveOrderIdRange(
			String orderIdFrom,
			String orderIdTo,
			String legacyOrderId
	) {
		boolean hasExplicitRange = StringUtils.hasText(orderIdFrom) || StringUtils.hasText(orderIdTo);

		Long from = parsePositiveLongFilter(orderIdFrom, "오더 ID FROM");
		Long to = parsePositiveLongFilter(orderIdTo, "오더 ID TO");

		if (!hasExplicitRange) {
			Long legacy = parsePositiveLongFilter(legacyOrderId, "오더 ID");
			if (legacy != null) {
				from = legacy;
				to = legacy;
			}
		}

		if (from != null && to != null && from > to) {
			throw new ResponseStatusException(
					HttpStatus.BAD_REQUEST,
					"오더 ID TO는 FROM보다 크거나 같아야 합니다. 단건 조회는 FROM과 TO를 같은 값으로 입력해 주세요."
			);
		}

		return new OrderIdRangeFilter(from, to);
	}

	private Long parsePositiveLongFilter(String value, String fieldLabel) {
		if (!StringUtils.hasText(value)) {
			return null;
		}

		try {
			long parsed = Long.parseLong(value.trim());
			if (parsed <= 0) {
				throw new NumberFormatException("positive value required");
			}
			return parsed;
		} catch (NumberFormatException e) {
			throw new ResponseStatusException(
					HttpStatus.BAD_REQUEST,
					fieldLabel + "는 1 이상의 정수로 입력해 주세요."
			);
		}
	}

	private String buildOrderIdRangeText(Long orderIdFrom, Long orderIdTo) {
		if (orderIdFrom == null && orderIdTo == null) {
			return "전체";
		}

		if (orderIdFrom != null && orderIdTo != null) {
			return orderIdFrom.equals(orderIdTo)
					? String.valueOf(orderIdFrom)
					: orderIdFrom + " ~ " + orderIdTo;
		}

		return orderIdFrom != null
				? orderIdFrom + " 이상"
				: orderIdTo + " 이하";
	}

	// 3) productCategoryId: all/빈값/오류 -> null
	private Long parseLongOrNullAllowAll(String v) {
		if (v == null)
			return null;
		String s = v.trim();
		if (s.isEmpty() || "all".equalsIgnoreCase(s))
			return null;
		try {
			return Long.valueOf(s);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	// 4) orderStatus: all/빈값 -> null, 잘못된 값 -> defaultValue (defaultValue도 null 가능)
	private OrderStatus parseOrderStatusOrNullWithDefault(String v, OrderStatus defaultValue) {
		if (v == null)
			return defaultValue;
		String s = v.trim();
		if (s.isEmpty() || "all".equalsIgnoreCase(s))
			return null;
		try {
			return OrderStatus.valueOf(s);
		} catch (IllegalArgumentException e) {
			return defaultValue;
		}
	}

	// 5) standard: all/빈값/오류 -> null
	private Boolean parseStandardOrNull(String standard) {
		if (standard == null)
			return null;
		String s = standard.trim().toLowerCase();
		if (s.isEmpty() || "all".equals(s))
			return null;
		if ("true".equals(s))
			return Boolean.TRUE;
		if ("false".equals(s))
			return Boolean.FALSE;
		return null;
	}

	// 6) 옵션 텍스트: " / "로 join (끝 찌꺼기/줄바꿈 없음)
	private String buildOptionsTextNoTrailing(OrderItem item) {
		if (item == null)
			return "";

		Map<String, String> parsedOptionMap = item.getParsedOptionMap();

		if ((parsedOptionMap == null || parsedOptionMap.isEmpty()) && item.getOptionJson() != null
				&& !item.getOptionJson().isBlank()) {
			try {
				parsedOptionMap = objectMapper.readValue(item.getOptionJson(),
						new TypeReference<Map<String, String>>() {
						});
			} catch (Exception e) {
				return "오류: 옵션 파싱 실패";
			}
		}

		if (parsedOptionMap == null || parsedOptionMap.isEmpty())
			return "";

		StringBuilder sb = new StringBuilder();
		int i = 0;
		for (Map.Entry<String, String> entry : parsedOptionMap.entrySet()) {
			if (i++ > 0)
				sb.append(" / ");
			sb.append(entry.getKey()).append(": ").append(entry.getValue());
		}
		return sb.toString();
	}

	// Null-safe getter
	private <T> String safe(Supplier<T> getter, String defaultValue) {
		try {
			T value = getter.get();
			return value != null ? value.toString() : defaultValue;
		} catch (Exception e) {
			return defaultValue;
		}
	}

	private String defaultIfNull(String value) {
		return (value != null) ? value : "";
	}

	@GetMapping("/nonStandardTaskDetail/{id}")
	public String nonStandardTaskDetail(@PathVariable Long id, Model model) {
		Task task = taskRepository.findById(id).orElseThrow();

		ObjectMapper objectMapper = new ObjectMapper();

		for (Order order : task.getOrders()) {
			// 1. OrderItem optionJson → parsedOptionMap
			OrderItem item = order.getOrderItem();
			if (item != null) {
				try {
					Map<String, String> parsed = objectMapper.readValue(item.getOptionJson(),
							new com.fasterxml.jackson.core.type.TypeReference<>() {
							});
					item.setParsedOptionMap(parsed);
				} catch (Exception e) {
					System.out.println("❌ 옵션 파싱 실패: " + e.getMessage());
				}
			}

			// 2. OrderImage 파일 사이즈 계산
			List<OrderImage> images = order.getOrderImages();
			if (images != null) {
				for (OrderImage image : images) {
					if (image.getPath() != null) {
						File file = new File(image.getPath());
						if (file.exists() && file.isFile()) {
							image.setFileSizeKb(file.length() / 1024); // KB 단위 저장
						} else {
							image.setFileSizeKb(0L); // 없으면 0 처리
						}
					} else {
						image.setFileSizeKb(0L);
					}
				}
			}
		}

		model.addAttribute("receipts",records.receipts(id));
        model.addAttribute("counts",task.getOrders().stream().filter(o->o.getStatus()!=null)
            .collect(java.util.stream.Collectors.groupingBy(o->o.getStatus().getLabel(),java.util.LinkedHashMap::new,java.util.stream.Collectors.counting())));
        model.addAttribute("previousCompanyNotes", taskCompanyNoteArchive.forManagement(id));
		model.addAttribute("task", task);
		return "administration/v2/management/order/nonStandard/taskDetail";
	}

	@GetMapping("/order-attachment/{orderId}/{asset}")
    @ResponseBody
    public ResponseEntity<org.springframework.core.io.Resource> orderAttachment(@PathVariable long orderId,@PathVariable String asset){
        return answerFiles.download(orderId,asset);
    }

    @GetMapping("/nonStandardOrderItemDetail/{orderId}")
	public String nonStandardOrderItemDetail(@PathVariable Long orderId, Model model) {
		nonStandardTaskListOrderDetailFragment(orderId, null, model);
        model.addAttribute("standaloneOrderDetail", true);
        return "administration/v2/management/order/nonStandard/orderItemDetail";
    }

    @PostMapping("/nonStandardOrderItemUpdate/{orderId}")
	public String updateNonStandardOrderItem(@PathVariable Long orderId,
			@RequestParam(value = "productCost", defaultValue = "0") int productCost,
			@RequestParam(value = "quantity", defaultValue = "0") int quantity,
			@RequestParam(value = "supplyPrice", defaultValue = "0") int supplyPrice,
			@RequestParam(value = "totalAmount", defaultValue = "0") int totalAmount,
			@RequestParam(value = "packingCost", defaultValue = "0") int packingCost,
			@RequestParam(value = "deliveryCost", defaultValue = "0") int deliveryCost,
			@RequestParam(value = "mirrorCuttingProduct", defaultValue = "false") boolean mirrorCuttingProduct,
			@RequestParam(value = "preferredDeliveryDate", required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate preferredDeliveryDate,
			@RequestParam("status") String statusStr, @RequestParam("deliveryMethodId") Optional<Long> deliveryMethodId,
			@RequestParam("assignedDeliveryHandlerId") Optional<Long> deliveryHandlerId,
			@RequestParam("productCategoryId") Optional<Long> productCategoryId,
			@RequestParam("companyId") Optional<Long> companyId,
			@RequestParam("requesterMemberId") Optional<Long> requesterMemberId,
            @RequestParam(required=false) String companyScope, @RequestParam(required=false) Long originalCompanyId,
            @RequestParam(required=false) Long originalTaskId, @RequestParam(required=false) String originalOrderVersion,
			@RequestParam(value = "zipCode", required = false) String zipCode,
			@RequestParam(value = "doName", required = false) String doName,
			@RequestParam(value = "siName", required = false) String siName,
			@RequestParam(value = "guName", required = false) String guName,
			@RequestParam(value = "roadAddress", required = false) String roadAddress,
			@RequestParam(value = "detailAddress", required = false) String detailAddress,
			@RequestParam(value = "siteZipCode", required = false) String siteZipCode,
			@RequestParam(value = "siteDoName", required = false) String siteDoName,
			@RequestParam(value = "siteSiName", required = false) String siteSiName,
			@RequestParam(value = "siteGuName", required = false) String siteGuName,
			@RequestParam(value = "siteRoadAddress", required = false) String siteRoadAddress,
			@RequestParam(value = "siteDetailAddress", required = false) String siteDetailAddress,
			@RequestParam(value = "ordererName", required = false) String ordererName,
			@RequestParam(value = "ordererPhone", required = false) String ordererPhone,
			@RequestParam(value = "optionJson", required = false) String optionJson,
			@RequestParam(value = "adminMemo", required = false) String adminMemo,
			@RequestParam(value = "dispatchCompleteMessage", required = false) String dispatchCompleteMessage,
			@RequestParam(value = "dispatchCompleteMessageSubmitted", defaultValue = "false") boolean dispatchCompleteMessageSubmitted,
			@RequestParam(value = "deleteAdminImageIds", required = false) List<Long> deleteAdminImageIds,
			@RequestParam(value = "adminImages", required = false) List<MultipartFile> adminImages,
			@RequestParam(value = "returnUrl", required = false) String returnUrl, Authentication authentication,
			RedirectAttributes redirectAttributes) {
		String redirectUrl = isSafeNonStandardTaskListReturnUrl(returnUrl) ? "redirect:" + returnUrl.trim()
				: "redirect:/management/v2/nonStandardTaskList";

		try {
			String updatedByUsername = resolveAuthenticatedUsername(authentication);

			nonStandardOrderItemService.updateNonStandardOrderItemWithSiteAddress(orderId, productCost, quantity,
					supplyPrice, totalAmount, packingCost, deliveryCost, mirrorCuttingProduct, preferredDeliveryDate,
					statusStr, deliveryMethodId, deliveryHandlerId, productCategoryId, companyId, requesterMemberId, zipCode,
					doName, siName, guName, roadAddress, detailAddress, siteZipCode, siteDoName, siteSiName, siteGuName,
					siteRoadAddress, siteDetailAddress, ordererName, ordererPhone, optionJson, adminMemo,
					dispatchCompleteMessage, dispatchCompleteMessageSubmitted, deleteAdminImageIds, adminImages,
					updatedByUsername, companyScope, originalCompanyId, originalTaskId, originalOrderVersion);

			redirectAttributes.addFlashAttribute("message", "주문 정보가 수정되었습니다.");
			return redirectUrl;

		} catch (IllegalArgumentException | IllegalStateException e) {
			redirectAttributes.addFlashAttribute("message", e.getMessage());
			return redirectUrl;
		}
	}

	private String resolveAuthenticatedUsername(Authentication authentication) {
		if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
			return "UNKNOWN";
		}

		return authentication.getName().trim();
	}

	private boolean isSafeNonStandardTaskListReturnUrl(String returnUrl) {
		if (returnUrl == null || returnUrl.isBlank()) {
			return false;
		}

		String trimmedReturnUrl = returnUrl.trim();

		return trimmedReturnUrl.startsWith("/management/v2/nonStandardTaskList") && !trimmedReturnUrl.startsWith("//")
				&& !trimmedReturnUrl.contains("://") && !trimmedReturnUrl.contains("\r")
				&& !trimmedReturnUrl.contains("\n");
	}

	@org.springframework.transaction.annotation.Transactional("v2Tx")
    @DeleteMapping("/order-image/delete/{id}")
	@ResponseBody
	public ResponseEntity<Void> deleteOrderImage(@PathVariable Long id) {
		OrderImage image = orderImageRepository.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("해당 이미지가 존재하지 않습니다."));
        if(image.getPath()==null || image.getOrder()==null)
            throw new IllegalArgumentException("연결된 발주 이미지를 확인해 주세요.");
        com.dev.HiddenBATHAuto.orderv2.V2Files.cleanup(v2UploadRoot, Paths.get(image.getPath()),true);
        orderImageRepository.delete(image); // ✅ DB 삭제
		return ResponseEntity.ok().build();
	}
    private DateRange buildDateRange(String startDateStr, String endDateStr) {
		String s = (startDateStr == null) ? "" : startDateStr.trim();
		String e = (endDateStr == null) ? "" : endDateStr.trim();

		LocalDateTime start = null;
		LocalDateTime end = null;

		LocalDate sd = parseYmdOrNull(s);
		LocalDate ed = parseYmdOrNull(e);

		if (sd != null)
			start = sd.atStartOfDay();
		if (ed != null)
			end = ed.atTime(LocalTime.MAX);

		return new DateRange(start, end, s, e);
	}

	private LocalDate parseYmdOrNull(String s) {
		if (s == null || s.isBlank())
			return null;
		try {
			return LocalDate.parse(s, YMD);
		} catch (Exception ex) {
			return null;
		}
	}

	private static class DateRange {
		private final LocalDateTime start;
		private final LocalDateTime end;
		private final String startDateStr;
		private final String endDateStr;

		DateRange(LocalDateTime start, LocalDateTime end, String startDateStr, String endDateStr) {
			this.start = start;
			this.end = end;
			this.startDateStr = startDateStr;
			this.endDateStr = endDateStr;
		}

		public LocalDateTime getStart() {
			return start;
		}

		public LocalDateTime getEnd() {
			return end;
		}

		public String getStartDateStr() {
			return startDateStr;
		}

		public String getEndDateStr() {
			return endDateStr;
		}
	}

	}
