package com.dev.HiddenBATHAuto.orderv2.service.order;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.PageRequest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import com.dev.HiddenBATHAuto.orderv2.model.task.audit.CustomerOrderSearchSnapshot;
import lombok.extern.slf4j.Slf4j;

import com.dev.HiddenBATHAuto.orderv2.dto.orderchange.OrderFieldChangeCommand;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationAudience;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderChangeSourceArea;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderWorkArea;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.auth.MemberRole;
import com.dev.HiddenBATHAuto.orderv2.model.auth.TeamCategory;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderImage;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderItem;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CompanyRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2MemberRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2TeamCategoryRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.caculate.V2DeliveryMethodRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderImageRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2TaskRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

@Slf4j
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@Transactional("v2Tx")
@RequiredArgsConstructor
public class V2OrderUpdateService {
    private final com.dev.HiddenBATHAuto.orderv2.V2OrderRecords records;
    private final com.dev.HiddenBATHAuto.orderv2.V2Billing billing;

	private static final String ADMIN_IMAGE_TYPE = "MANAGEMENT";
	private static final String SITE_DELIVERY_METHOD_NAME = "현장배송";

	private static final Long PRODUCTION_TEAM_ID = 2L;
	private static final Set<String> REAL_ORDER_PRODUCT_CATEGORY_NAMES = Set.of(
			"슬라이드장", "상부장", "하부장", "플랩장", "거울", "LED거울", "욕실용품"
	);

	private static final Set<String> OPTION_VALUE_FIXED_KEYS = Set.of("카테고리", "제품시리즈", "제품시리즈ID");

	/*
	 * 제품시리즈ID는 기존 DB 제품과 연결된 경우에만 존재하는 선택적 메타데이터입니다.
	 * 신규 등록 방식으로 만들어진 규격제품은 이 키가 없거나 값이 비어 있어도 정상 데이터로 취급합니다.
	 */
	private static final Set<String> OPTION_OPTIONAL_FIXED_KEYS = Set.of("제품시리즈ID");

	private static final Set<String> OPTION_DELETE_BLOCKED_KEYS = Set.of("카테고리", "제품시리즈", "제품시리즈ID", "제품명", "사이즈",
			"색상");

	private final V2OrderRepository orderRepository;
	private final V2DeliveryMethodRepository deliveryMethodRepository;
	private final V2MemberRepository memberRepository;
	private final V2TeamCategoryRepository teamCategoryRepository;
	private final V2CompanyRepository companyRepository;
	private final V2TaskRepository taskRepository;
    private final V2OrderTransferAmounts orderTransferAmounts;
    private final V2TaskCompanyNoteArchive taskCompanyNoteArchive;
    @PersistenceContext(unitName="orderV2") private EntityManager entityManager;
	private final V2OrderImageRepository orderImageRepository;
	private final V2DeliveryOrderIndexService deliveryOrderIndexService;
	private final ObjectMapper objectMapper;
	private final V2OrderCheckStatusService orderCheckStatusService;
	private final V2OrderChangeAuditService orderChangeAuditService;

	@Value("${spring.upload.path}")
	private String uploadRootPath;

	/**
	 * 기존 호출부 보호용 오버로드입니다. 기존 화면에서는 현장주소 input이 없으므로 DB에 저장된 현장주소를 그대로 유지합니다.
	 */
	@Transactional("v2Tx")
	public void updateOrder(Long orderId, int productCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, List<Long> deleteAdminImageIds,
			List<MultipartFile> adminImages, String adminMemo) {
		Order order = getOrderOrThrow(orderId);

		updateOrder(orderId, productCost, order.getQuantity(), order.getSupplyPrice(), order.getTotalAmount(),
				order.getPackingCost(), order.getDeliveryCost(), preferredDeliveryDate, statusStr, deliveryMethodId,
				deliveryHandlerId, productCategoryId, companyId, requesterMemberId, order.getZipCode(),
				order.getDoName(), order.getSiName(), order.getGuName(), order.getRoadAddress(),
				order.getDetailAddress(), order.getSiteZipCode(), order.getSiteDoName(), order.getSiteSiName(),
				order.getSiteGuName(), order.getSiteRoadAddress(), order.getSiteDetailAddress(), order.getOrdererName(),
				order.getOrdererPhone(), order.getOrderItem() != null ? order.getOrderItem().getOptionJson() : null,
				deleteAdminImageIds, adminImages, adminMemo, null, false, null);
	}

	@Transactional("v2Tx")
	public void updateOrder(Long orderId, int productCost, int quantity, int supplyPrice, int totalAmount,
			int packingCost, int deliveryCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, String zipCode, String doName, String siName,
			String guName, String roadAddress, String detailAddress, String ordererName, String ordererPhone,
			String optionJson, List<Long> deleteAdminImageIds, List<MultipartFile> adminImages, String adminMemo) {
		Order order = getOrderOrThrow(orderId);
		updateOrder(orderId, productCost, quantity, supplyPrice, totalAmount, packingCost, deliveryCost,
				preferredDeliveryDate, statusStr, deliveryMethodId, deliveryHandlerId, productCategoryId, companyId,
				requesterMemberId, zipCode, doName, siName, guName, roadAddress, detailAddress, order.getSiteZipCode(),
				order.getSiteDoName(), order.getSiteSiName(), order.getSiteGuName(), order.getSiteRoadAddress(),
				order.getSiteDetailAddress(), ordererName, ordererPhone, optionJson, deleteAdminImageIds, adminImages,
				adminMemo, null, false, null);
	}

	@Transactional("v2Tx")
	public void updateOrder(Long orderId, int productCost, int quantity, int supplyPrice, int totalAmount,
			int packingCost, int deliveryCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, String zipCode, String doName, String siName,
			String guName, String roadAddress, String detailAddress, String ordererName, String ordererPhone,
			String optionJson, List<Long> deleteAdminImageIds, List<MultipartFile> adminImages, String adminMemo,
			String updatedByUsername) {
		Order order = getOrderOrThrow(orderId);
		updateOrder(orderId, productCost, quantity, supplyPrice, totalAmount, packingCost, deliveryCost,
				preferredDeliveryDate, statusStr, deliveryMethodId, deliveryHandlerId, productCategoryId, companyId,
				requesterMemberId, zipCode, doName, siName, guName, roadAddress, detailAddress, order.getSiteZipCode(),
				order.getSiteDoName(), order.getSiteSiName(), order.getSiteGuName(), order.getSiteRoadAddress(),
				order.getSiteDetailAddress(), ordererName, ordererPhone, optionJson, deleteAdminImageIds, adminImages,
				adminMemo, null, false, updatedByUsername);
	}

	/**
	 * 기존 상세 화면 호환용입니다. dispatchCompleteMessageSubmitted가 true일 때만 출고완료 메시지를 수정합니다.
	 */
	@Transactional("v2Tx")
	public void updateOrder(Long orderId, int productCost, int quantity, int supplyPrice, int totalAmount,
			int packingCost, int deliveryCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, String zipCode, String doName, String siName,
			String guName, String roadAddress, String detailAddress, String ordererName, String ordererPhone,
			String optionJson, List<Long> deleteAdminImageIds, List<MultipartFile> adminImages, String adminMemo,
			String dispatchCompleteMessage, boolean dispatchCompleteMessageSubmitted, String updatedByUsername) {
		Order order = getOrderOrThrow(orderId);
		updateOrder(orderId, productCost, quantity, supplyPrice, totalAmount, packingCost, deliveryCost,
				preferredDeliveryDate, statusStr, deliveryMethodId, deliveryHandlerId, productCategoryId, companyId,
				requesterMemberId, zipCode, doName, siName, guName, roadAddress, detailAddress, order.getSiteZipCode(),
				order.getSiteDoName(), order.getSiteSiName(), order.getSiteGuName(), order.getSiteRoadAddress(),
				order.getSiteDetailAddress(), ordererName, ordererPhone, optionJson, deleteAdminImageIds, adminImages,
				adminMemo, dispatchCompleteMessage, dispatchCompleteMessageSubmitted, updatedByUsername);
	}

	/**
	 * 현장주소까지 함께 수정하는 기존 호출부 보호용 메서드입니다.
	 * 거울 재단 상품 여부는 기존 DB 값을 유지합니다.
	 */
	@Transactional("v2Tx")
	public void updateOrder(Long orderId, int productCost, int quantity, int supplyPrice, int totalAmount,
			int packingCost, int deliveryCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, String zipCode, String doName, String siName,
			String guName, String roadAddress, String detailAddress, String siteZipCode, String siteDoName,
			String siteSiName, String siteGuName, String siteRoadAddress, String siteDetailAddress, String ordererName,
			String ordererPhone, String optionJson, List<Long> deleteAdminImageIds, List<MultipartFile> adminImages,
			String adminMemo, String dispatchCompleteMessage, boolean dispatchCompleteMessageSubmitted,
			String updatedByUsername) {
		Order order = getOrderOrThrow(orderId);

		updateOrder(orderId, productCost, quantity, supplyPrice, totalAmount, packingCost, deliveryCost,
				preferredDeliveryDate, statusStr, deliveryMethodId, deliveryHandlerId, productCategoryId, companyId,
				requesterMemberId, zipCode, doName, siName, guName, roadAddress, detailAddress, siteZipCode,
				siteDoName, siteSiName, siteGuName, siteRoadAddress, siteDetailAddress, ordererName, ordererPhone,
				optionJson, deleteAdminImageIds, adminImages, adminMemo, dispatchCompleteMessage,
				dispatchCompleteMessageSubmitted, updatedByUsername, order.isMirrorCuttingProduct());
	}

	/**
	 * 현장주소와 거울 재단 상품 여부까지 함께 수정하는 기존 실제 처리 메서드입니다.
	 *
	 * <p>기존 호출부 호환을 위해 주소 입력이 비어 있으면 현재 DB 주소를 유지하는 기존 동작을 보존합니다.</p>
	 */
	@Transactional("v2Tx")
	public void updateOrder(Long orderId, int productCost, int quantity, int supplyPrice, int totalAmount,
			int packingCost, int deliveryCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, String zipCode, String doName, String siName,
			String guName, String roadAddress, String detailAddress, String siteZipCode, String siteDoName,
			String siteSiName, String siteGuName, String siteRoadAddress, String siteDetailAddress, String ordererName,
			String ordererPhone, String optionJson, List<Long> deleteAdminImageIds, List<MultipartFile> adminImages,
			String adminMemo, String dispatchCompleteMessage, boolean dispatchCompleteMessageSubmitted,
			String updatedByUsername, boolean mirrorCuttingProduct) {
		updateOrderInternal(
				orderId, productCost, quantity, supplyPrice, totalAmount, packingCost, deliveryCost,
				preferredDeliveryDate, statusStr, deliveryMethodId, deliveryHandlerId, productCategoryId, companyId,
				requesterMemberId, zipCode, doName, siName, guName, roadAddress, detailAddress, siteZipCode,
				siteDoName, siteSiName, siteGuName, siteRoadAddress, siteDetailAddress, ordererName, ordererPhone,
				optionJson, deleteAdminImageIds, adminImages, adminMemo, dispatchCompleteMessage,
				dispatchCompleteMessageSubmitted, updatedByUsername, mirrorCuttingProduct,
				false, null, null, null, null
		);
	}

	/**
	 * /management/nonStandardTaskList 넓게보기 전용 저장 진입점입니다.
	 *
	 * <p>넓게보기 폼은 일반주소/현장주소의 모든 필드를 항상 제출하므로, 빈 si/gu/detail 값도
	 * 현재 화면의 명시적인 값으로 취급합니다. 이를 통해 Daum 주소검색으로 다른 지역으로 변경할 때
	 * 이전 주소의 시/구가 다시 살아나는 문제와 상세주소를 비울 수 없는 문제를 방지합니다.</p>
	 */
	@Transactional("v2Tx")
	public void updateOrderWithExplicitAddressValues(Long orderId, int productCost, int quantity, int supplyPrice, int totalAmount,
			int packingCost, int deliveryCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, String zipCode, String doName, String siName,
			String guName, String roadAddress, String detailAddress, String siteZipCode, String siteDoName,
			String siteSiName, String siteGuName, String siteRoadAddress, String siteDetailAddress, String ordererName,
			String ordererPhone, String optionJson, List<Long> deleteAdminImageIds, List<MultipartFile> adminImages,
			String adminMemo, String dispatchCompleteMessage, boolean dispatchCompleteMessageSubmitted,
			String updatedByUsername, boolean mirrorCuttingProduct, String companyScope, Long originalCompanyId, Long originalTaskId,
            String originalOrderVersion) {
		updateOrderInternal(
				orderId, productCost, quantity, supplyPrice, totalAmount, packingCost, deliveryCost,
				preferredDeliveryDate, statusStr, deliveryMethodId, deliveryHandlerId, productCategoryId, companyId,
				requesterMemberId, zipCode, doName, siName, guName, roadAddress, detailAddress, siteZipCode,
				siteDoName, siteSiName, siteGuName, siteRoadAddress, siteDetailAddress, ordererName, ordererPhone,
				optionJson, deleteAdminImageIds, adminImages, adminMemo, dispatchCompleteMessage,
				dispatchCompleteMessageSubmitted, updatedByUsername, mirrorCuttingProduct,
				true, companyScope, originalCompanyId, originalTaskId, originalOrderVersion
		);
	}

	private void updateOrderInternal(Long orderId, int productCost, int quantity, int supplyPrice, int totalAmount,
			int packingCost, int deliveryCost, LocalDate preferredDeliveryDate, String statusStr,
			Optional<Long> deliveryMethodId, Optional<Long> deliveryHandlerId, Optional<Long> productCategoryId,
			Optional<Long> companyId, Optional<Long> requesterMemberId, String zipCode, String doName, String siName,
			String guName, String roadAddress, String detailAddress, String siteZipCode, String siteDoName,
			String siteSiName, String siteGuName, String siteRoadAddress, String siteDetailAddress, String ordererName,
			String ordererPhone, String optionJson, List<Long> deleteAdminImageIds, List<MultipartFile> adminImages,
			String adminMemo, String dispatchCompleteMessage, boolean dispatchCompleteMessageSubmitted,
			String updatedByUsername, boolean mirrorCuttingProduct,
			boolean explicitAddressValues, String companyScope, Long originalCompanyId, Long originalTaskId,
            String originalOrderVersion) {
		Order order = getOrderOrThrow(orderId);

		Task source = order.getTask();
        if (source == null) throw new IllegalStateException("이 오더의 원 발주를 찾을 수 없습니다.");
        if (explicitAddressValues) {
            entityManager.refresh(source, LockModeType.PESSIMISTIC_WRITE);
            entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
            if (!Objects.equals(source.getId(), order.getTask().getId())
                    || (originalTaskId != null && !Objects.equals(source.getId(), originalTaskId))) {
                throw new IllegalStateException("다른 관리자가 이 오더를 이동했습니다. 발주를 다시 열어 주세요.");
            }
        }
        Company sourceCompany = source.getRequestedBy() == null ? null : source.getRequestedBy().getCompany();
        Long currentCompany = sourceCompany == null ? null : sourceCompany.getId();
        if (originalCompanyId != null && !Objects.equals(originalCompanyId, currentCompany)) {
            throw new IllegalStateException("업체가 변경되었습니다. 발주를 다시 열어 주세요.");
        }
        if(currentCompany==null)throw new IllegalStateException("업체를 확인해 주세요.");
        billing.lockCompany(currentCompany);
        var linkedBill=billing.locked(orderId);
        boolean changedPrice=productCost!=order.getProductCost()||supplyPrice!=order.getSupplyPrice()||totalAmount!=order.getTotalAmount();
        if(changedPrice){
            if(!explicitAddressValues || !Objects.equals(originalOrderVersion,transferEditVersion(order)) ||
                productCost<0 || supplyPrice<0 || totalAmount<0 || (totalAmount!=supplyPrice &&
                totalAmount!=(long)supplyPrice+((long)supplyPrice+5)/10))
                throw new IllegalArgumentException("가격 및 화면 버전을 확인한 후 다시 시도해 주세요.");
        }
        if(linkedBill==null||linkedBill.cancelled())throw new IllegalArgumentException("취소 또는 청구 누락 발주입니다.");
        if(linkedBill!=null) {
            if (parseOrderStatus(statusStr)!=order.getStatus())
                throw new IllegalArgumentException("V2 발주는 승인 또는 팀별 완료 메뉴에서 상태를 변경해 주세요.");
            if (quantity!=order.getQuantity() || deliveryCost!=order.getDeliveryCost() || packingCost!=order.getPackingCost()
                || !Objects.equals(normalizeId(productCategoryId).orElse(null),order.getProductCategory()==null?null:order.getProductCategory().getId()))
                throw new IllegalArgumentException("V2 발주의 제품과 금액은 결제 내역과 일치해야 합니다.");
            if (optionJson!=null && !optionJson.isBlank() && order.getOrderItem()!=null &&
                !parseOptionJson(optionJson).equals(parseOptionJson(order.getOrderItem().getOptionJson())))
                throw new IllegalArgumentException("결제에 연결된 제품 옵션을 변경할 수 없습니다.");
        }
        boolean transfer = companyId.isPresent() && !Objects.equals(currentCompany, companyId.get());
        boolean split = transfer && "ORDER".equals(companyScope);
        if (transfer && (!explicitAddressValues || currentCompany == null || originalCompanyId == null
                || originalTaskId == null || !(split || "TASK".equals(companyScope)))) {
            throw new IllegalArgumentException("발주관리에서 오더를 다시 열고 업체 변경 범위를 선택해 주세요.");
        }

        if (transfer && !Objects.equals(originalOrderVersion, transferEditVersion(order))) {
            throw new IllegalStateException("화면을 연 뒤 오더 또는 발주 금액이 변경되었습니다. 최신 내용을 다시 열어 업체를 변경해 주세요.");
        }

        Map<Order, ProductionVisibleOrderSnapshot> siblingSnapshots = new LinkedHashMap<>();
        Map<Order, CustomerOrderSearchSnapshot> siblingSearch = new LinkedHashMap<>();
        Member representative = null;
        if (transfer) {
            representative = memberRepository.findTransferRepresentative(companyId.orElseThrow(),
                    MemberRole.CUSTOMER_REPRESENTATIVE, PageRequest.of(0, 1))
                    .stream().findFirst().orElseThrow(() ->
                            new IllegalStateException("선택한 업체에 활성 대표회원이 없습니다."));
            var members = orderRepository.lockOrdersForTaskTransfer(source.getId());
            if (members.size()==1) split=false;
            if (split) records.beforeTransfer(order);
            if (!split) {
                for (Order sibling : members) {
                    records.beforeTransfer(sibling);
                    billing.transfer(sibling,companyId.orElseThrow(),source.getId(),false,representative.getId());
                    if (!sibling.getId().equals(orderId)) {
                        siblingSnapshots.put(sibling, ProductionVisibleOrderSnapshot.from(sibling));
                        siblingSearch.put(sibling, CustomerOrderSearchSnapshot.from(sibling));
                    }
                }
            }
        }
        var beforeSnapshot = ProductionVisibleOrderSnapshot.from(order);
        var customerSearchBefore = CustomerOrderSearchSnapshot.from(order);
        var amounts = explicitAddressValues ? orderTransferAmounts.prepare(source, order, split, productCost,
                quantity, supplyPrice, totalAmount, packingCost, deliveryCost) : null;
        boolean adminImageChanged = hasDeleteIds(deleteAdminImageIds) || hasUploadFiles(adminImages);

		OrderStatus status = parseOrderStatus(statusStr);
		if (amounts != null) {
            amounts.applyLine(order);
            source.setTotalPrice(amounts.sourceTotal());
        } else {
            MoneySnapshot moneySnapshot = normalizeMoney(productCost, quantity, supplyPrice, totalAmount);
            order.setProductCost(moneySnapshot.productCost());
            order.setQuantity(moneySnapshot.quantity());
            order.setSupplyPrice(moneySnapshot.supplyPrice());
            order.setTotalAmount(moneySnapshot.totalAmount());
            order.setPackingCost(nonNegative(packingCost, "포장비"));
            order.setDeliveryCost(nonNegative(deliveryCost, "배송비"));
        }
        order.setMirrorCuttingProduct(mirrorCuttingProduct);
        if (order.getOrderItem() != null) order.getOrderItem().setQuantity(order.getQuantity());

        order.setPreferredDeliveryDate(preferredDeliveryDate != null ? preferredDeliveryDate.atStartOfDay() : null);
		order.setStatus(status);

		normalizeId(deliveryMethodId).ifPresentOrElse(id -> {
			var method = deliveryMethodRepository.findById(id)
					.orElseThrow(() -> new IllegalArgumentException("Invalid deliveryMethodId. id=" + id));
			billing.checkShipping(order,method,order.getDeliveryCost());
            order.setDeliveryMethod(method);
		}, () -> {billing.checkShipping(order,null,order.getDeliveryCost());order.setDeliveryMethod(null);});

		boolean deliveryAssignmentAllowed = isDeliveryAssignmentAllowedStatus(status);
		boolean siteDelivery = isSiteDeliveryMethod(order);
		boolean handlerRequired = isDeliveryHandlerRequired(order);

		applyDeliveryAddress(order, siteDelivery, explicitAddressValues, zipCode, doName, siName, guName, roadAddress, detailAddress,
				siteZipCode, siteDoName, siteSiName, siteGuName, siteRoadAddress, siteDetailAddress);

		applyDeliveryHandler(order, preferredDeliveryDate, deliveryHandlerId, deliveryAssignmentAllowed,
				handlerRequired);

		normalizeId(productCategoryId).ifPresentOrElse(id -> {
			TeamCategory category = teamCategoryRepository.findById(id)
					.orElseThrow(() -> new IllegalArgumentException("Invalid productCategoryId. id=" + id));

			/*
			 * 신규/변경 제품 카테고리는 실제 7개만 허용합니다.
			 * 다만 과거 데이터가 이미 재단 등 레거시 카테고리를 가지고 있는 경우,
			 * 다른 필드만 수정할 때 현재 카테고리를 그대로 유지하는 것은 허용합니다.
			 */
			Long currentCategoryId = order.getProductCategory() != null ? order.getProductCategory().getId() : null;
			boolean preservingLegacyCategory = Objects.equals(currentCategoryId, id);
			if (!isRealOrderProductCategory(category) && !preservingLegacyCategory) {
				throw new IllegalArgumentException(
						"제품 카테고리는 슬라이드장/상부장/하부장/플랩장/거울/LED거울/욕실용품 중 하나만 새로 지정할 수 있습니다."
				);
			}

			order.setProductCategory(category);
		}, () -> order.setProductCategory(null));

        if (transfer) {
            // 입금 배분과 사용 포인트는 원 업체에 귀속된다.
            if (split) {
                Task destination = new Task();
                destination.setRequestedBy(representative);
                destination.setManagedBy(source.getManagedBy());
                destination.setStatus(com.dev.HiddenBATHAuto.orderv2.model.task.TaskStatus.REQUESTED);
                // 신청일 기준 조회와 매출 귀속 월을 보존한다. 실제 분리 시각은 변경이력에 남는다.
                if (source.getCreatedAt() != null) destination.setCreatedAt(source.getCreatedAt());
                destination.setUpdatedAt(LocalDateTime.now());
                destination.setTotalPrice(amounts.destinationTotal());
                order.setTask(taskRepository.save(destination));
                billing.transfer(order,companyId.orElseThrow(),order.getTask().getId(),true,representative.getId());
            } else {
                billing.refresh(currentCompany,source.getId(),"거래처 변경 · 청구 조정");
                taskCompanyNoteArchive.archiveForTransfer(source, companyId.orElseThrow(), updatedByUsername);
                source.setRequestedBy(representative);
            }
            source.setUpdatedAt(LocalDateTime.now());
        } else {
            updateRequesterIfNeeded(order, normalizeId(companyId), normalizeId(requesterMemberId));
        }
        if(linkedBill==null) updateOrderItemOptionJson(order, optionJson);

		order.setOrdererName(normalizeNullableText(ordererName));
		order.setOrdererPhone(normalizeNullableText(ordererPhone));
		order.setAdminMemo(normalizeNullableText(adminMemo));

		if (dispatchCompleteMessageSubmitted) {
			order.setDispatchCompleteMessage(normalizeNullableText(dispatchCompleteMessage));
		}

		order.setUpdatedAt(LocalDateTime.now());

		deleteAdminImages(order, deleteAdminImageIds);
		saveAdminImages(order, adminImages);

		/*
		 * 배송희망일은 DeliveryOrderIndex보다 먼저 DB에 반영합니다.
		 * 영속성 컨텍스트의 종료 시점 dirty checking에만 의존하지 않고 명시적으로 flush하여,
		 * 관리자 넓게보기에서 변경한 Order.preferredDeliveryDate와 배송순서 날짜가
		 * 반드시 같은 트랜잭션 안에서 동일한 값으로 동기화되도록 합니다.
		 */
		orderRepository.saveAndFlush(order);
        if(changedPrice)billing.changePrice(order,currentCompany,transfer,null);
        else if(transfer)billing.refresh(companyId.orElseThrow(),order.getTask().getId(),"거래처 변경 · 신규 접수");
        else billing.notice(currentCompany,order.getTask().getId(),"관리자 발주 수정");

		/*
		 * 취소, 담당자 제거, 배송일 변경, 담당자 변경, 배송수단/상태에 따른 index 구간 변경을
		 * 모두 V2DeliveryOrderIndexService 한 곳에서 처리합니다.
		 */
		deliveryOrderIndexService.ensureIndex(order);

		String operation = split ? "MANAGEMENT_COMPANY_TRANSFER_ORDER"
                : transfer ? "MANAGEMENT_COMPANY_TRANSFER_TASK" : "MANAGEMENT_ORDER_UPDATE";
        String label = split ? "관리자 업체 변경(오더 단건)"
                : transfer ? "관리자 업체 변경(발주 전체)" : "관리자 주문 수정";
        for (var entry : siblingSnapshots.entrySet()) {
            auditManagementEdit(entry.getKey(), entry.getValue(), siblingSearch.get(entry.getKey()),
                    false, updatedByUsername, operation, label, orderId);
        }
        auditManagementEdit(order, beforeSnapshot, customerSearchBefore, adminImageChanged,
                updatedByUsername, operation, label, orderId);
    }

    private void auditManagementEdit(Order order, ProductionVisibleOrderSnapshot beforeSnapshot,
            CustomerOrderSearchSnapshot customerSearchBefore, boolean adminImageChanged, String updatedByUsername,
            String operation, String label, Long submittedOrderId) {
        ProductionVisibleOrderSnapshot afterSnapshot = ProductionVisibleOrderSnapshot.from(order);
		boolean managementChanged = adminImageChanged || !Objects.equals(beforeSnapshot, afterSnapshot);

        if (managementChanged) {
            Member actor = updatedByUsername == null || updatedByUsername.isBlank()
                    ? null
                    : memberRepository.findByUsername(updatedByUsername.trim()).orElse(null);
            String actorUsername = actor != null ? actor.getUsername() : updatedByUsername;
            String actorDisplayName = actor != null && actor.getName() != null && !actor.getName().isBlank()
                    ? actor.getName().trim()
                    : actorUsername;

            if (!"MANAGEMENT_ORDER_UPDATE".equals(operation)) {
                orderCheckStatusService.markRevisedAfterProductionCheckIfNeeded(order, actorUsername, true,
                        "업체 변경 · " + beforeSnapshot.requesterCompanyId() + " → " + afterSnapshot.requesterCompanyId());
            }
            orderChangeAuditService.recordOrderChange(
                    order,
                    OrderChangeSourceArea.MANAGEMENT,
                    actor != null ? actor.getId() : null,
                    actorUsername,
                    actorDisplayName,
                    operation, label,
                    "/management/v2/nonStandardOrderItemUpdate/" + submittedOrderId,
                    buildOrderChangeCommands(beforeSnapshot, afterSnapshot, adminImageChanged),
                    OrderNotificationAudience.RELATED_USERS,
                    null,
                    null,
                    extractEntityId(beforeSnapshot.assignedDeliveryHandlerId()) != null
                            ? List.of(extractEntityId(beforeSnapshot.assignedDeliveryHandlerId()))
                            : List.of(),
                    customerSearchBefore
            );
        }
		}

    private Long extractEntityId(String entityLabel) {
        if (entityLabel == null || entityLabel.isBlank()) return null;
        String firstToken = entityLabel.split("\\s*/\\s*", 2)[0].trim();
        try {
            long value = Long.parseLong(firstToken);
            return value > 0 ? value : null;
        } catch (NumberFormatException ignore) {
            return null;
        }
    }

	private Order getOrderOrThrow(Long orderId) {
		return orderRepository.findById(orderId)
				.orElseThrow(() -> new IllegalArgumentException("Order not found. orderId=" + orderId));
	}

	private void applyDeliveryAddress(Order order, boolean siteDelivery, boolean explicitAddressValues,
			String zipCode, String doName, String siName, String guName, String roadAddress, String detailAddress,
			String siteZipCode, String siteDoName, String siteSiName, String siteGuName, String siteRoadAddress,
			String siteDetailAddress) {
		String resolvedZipCode = resolveSubmittedAddressValue(zipCode, order.getZipCode(), explicitAddressValues);
		String resolvedDoName = resolveSubmittedAddressValue(doName, order.getDoName(), explicitAddressValues);
		String resolvedSiName = resolveSubmittedAddressValue(siName, order.getSiName(), explicitAddressValues);
		String resolvedGuName = resolveSubmittedAddressValue(guName, order.getGuName(), explicitAddressValues);
		String resolvedRoadAddress = resolveSubmittedAddressValue(roadAddress, order.getRoadAddress(), explicitAddressValues);
		String resolvedDetailAddress = resolveSubmittedAddressValue(detailAddress, order.getDetailAddress(), explicitAddressValues);

		order.setZipCode(resolvedZipCode);
		order.setDoName(resolvedDoName);
		order.setSiName(resolvedSiName);
		order.setGuName(resolvedGuName);
		order.setRoadAddress(resolvedRoadAddress);
		order.setDetailAddress(resolvedDetailAddress);

		if (siteDelivery) {
			String resolvedSiteZipCode = resolveSubmittedAddressValue(siteZipCode, order.getSiteZipCode(), explicitAddressValues);
			String resolvedSiteDoName = resolveSubmittedAddressValue(siteDoName, order.getSiteDoName(), explicitAddressValues);
			String resolvedSiteSiName = resolveSubmittedAddressValue(siteSiName, order.getSiteSiName(), explicitAddressValues);
			String resolvedSiteGuName = resolveSubmittedAddressValue(siteGuName, order.getSiteGuName(), explicitAddressValues);
			String resolvedSiteRoadAddress = resolveSubmittedAddressValue(siteRoadAddress, order.getSiteRoadAddress(), explicitAddressValues);
			String resolvedSiteDetailAddress = resolveSubmittedAddressValue(siteDetailAddress, order.getSiteDetailAddress(), explicitAddressValues);

			if (resolvedSiteRoadAddress == null) {
				throw new IllegalArgumentException("현장배송 선택 시 현장주소는 필수입니다.");
			}

			order.setSiteZipCode(resolvedSiteZipCode);
			order.setSiteDoName(resolvedSiteDoName);
			order.setSiteSiName(resolvedSiteSiName);
			order.setSiteGuName(resolvedSiteGuName);
			order.setSiteRoadAddress(resolvedSiteRoadAddress);
			order.setSiteDetailAddress(resolvedSiteDetailAddress);
			return;
		}

		if (resolvedRoadAddress == null) {
			throw new IllegalArgumentException("현장배송이 아닌 경우 배송주소는 필수입니다.");
		}

		clearSiteAddress(order);
	}

	private String normalizeNullableText(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private void clearSiteAddress(Order order) {
		order.setSiteZipCode(null);
		order.setSiteDoName(null);
		order.setSiteSiName(null);
		order.setSiteGuName(null);
		order.setSiteRoadAddress(null);
		order.setSiteDetailAddress(null);
	}

	private void applyDeliveryHandler(Order order, LocalDate preferredDeliveryDate, Optional<Long> deliveryHandlerId,
			boolean deliveryAssignmentAllowed, boolean handlerRequired) {
		if (!deliveryAssignmentAllowed) {
			clearDeliveryAssignment(order);
			return;
		}

		/*
		 * 화물/방문/택배 등 배송팀 담당자 비대상 배송수단은 요청 파라미터에
		 * 담당자 ID가 들어와도 기존 배정을 유지하지 않고 즉시 해제합니다.
		 * 이후 ensureIndex()가 기존 DeliveryOrderIndex까지 삭제/재정렬합니다.
		 */
		if (!V2DeliveryMethodAssignmentPolicy.allowsHandler(order.getDeliveryMethod())) {
			clearDeliveryAssignment(order);
			return;
		}

		Optional<Long> normalizedHandlerId = normalizeId(deliveryHandlerId);
		String methodName = getDeliveryMethodName(order).orElse("배송수단");

		/*
		 * 직배송/현장배송처럼 담당자 필수 배송수단은 기존 담당자가 이미 있으면
		 * 호출부에서 담당자 파라미터가 누락되더라도 기존 배정을 유지합니다.
		 * 고객 발주/취소에서 활성 상태로 변경하는 경우에는 기존 담당자가 없으므로
		 * 아래 필수 검증에 따라 새 담당자를 반드시 선택해야 합니다.
		 */
		if (handlerRequired && normalizedHandlerId.isEmpty() && order.getAssignedDeliveryHandler() != null) {
			if (preferredDeliveryDate == null) {
				throw new IllegalArgumentException("배송팀 담당자를 지정하는 경우 배송희망일은 필수입니다.");
			}

			Member existingHandler = order.getAssignedDeliveryHandler();
			validateDeliveryTeamHandler(existingHandler);
			order.setAssignedDeliveryTeam(existingHandler.getTeamCategory());
			return;
		}

		if (handlerRequired && normalizedHandlerId.isEmpty()) {
			throw new IllegalArgumentException(methodName + " 선택 시 배송팀 담당자는 필수입니다.");
		}

		if (normalizedHandlerId.isEmpty()) {
			clearDeliveryAssignment(order);
			return;
		}

		if (preferredDeliveryDate == null) {
			throw new IllegalArgumentException("배송팀 담당자를 지정하는 경우 배송희망일은 필수입니다.");
		}

		Long handlerId = normalizedHandlerId.get();
		Member member = memberRepository.findById(handlerId)
				.orElseThrow(() -> new IllegalArgumentException("Invalid deliveryHandlerId. id=" + handlerId));

		validateDeliveryTeamHandler(member);

		order.setAssignedDeliveryHandler(member);
		order.setAssignedDeliveryTeam(member.getTeamCategory());
	}

	private boolean isDeliveryAssignmentAllowedStatus(OrderStatus status) {
		return status == OrderStatus.CONFIRMED
				|| status == OrderStatus.PRODUCTION_DONE
				|| status == OrderStatus.DISPATCH_DONE
				|| status == OrderStatus.DELIVERY_DONE;
	}

	private void clearDeliveryAssignment(Order order) {
		order.setAssignedDeliveryHandler(null);
		order.setAssignedDeliveryTeam(null);
	}

	private void validateDeliveryTeamHandler(Member member) {
		if (member == null || member.getTeam() == null || !"배송팀".equals(member.getTeam().getName())) {
			throw new IllegalArgumentException("배송팀 직원만 담당자로 지정할 수 있습니다.");
		}

		if (!member.isEnabled()) {
			throw new IllegalArgumentException("비활성화된 직원은 담당자로 지정할 수 없습니다.");
		}
	}

	private boolean hasDeleteIds(List<Long> ids) {
		if (ids == null || ids.isEmpty()) {
			return false;
		}
		return ids.stream().anyMatch(id -> id != null && id > 0);
	}

	private boolean hasUploadFiles(List<MultipartFile> files) {
		if (files == null || files.isEmpty()) {
			return false;
		}
		return files.stream().anyMatch(file -> file != null && !file.isEmpty());
	}

	private List<OrderFieldChangeCommand> buildOrderChangeCommands(
            ProductionVisibleOrderSnapshot before,
            ProductionVisibleOrderSnapshot after,
            boolean adminImageChanged
    ) {
        List<OrderFieldChangeCommand> changes = new ArrayList<>();

        addManagementChange(changes, "status", "발주상태", before.statusName(), after.statusName());
        addManagementChange(changes, "productCategory", "생산팀 카테고리",
                before.productCategoryId(), after.productCategoryId());
        addManagementChange(changes, "mirrorCuttingProduct", "거울 재단 상품 여부",
                before.mirrorCuttingProduct(), after.mirrorCuttingProduct());
        addManagementChange(changes, "preferredDeliveryDate", "배송희망일",
                before.preferredDeliveryDate(), after.preferredDeliveryDate());
        addManagementChange(changes, "deliveryMethod", "배송수단",
                before.deliveryMethodId(), after.deliveryMethodId());
        addManagementChange(changes, "assignedDeliveryTeam", "배송팀 카테고리",
                before.assignedDeliveryTeamId(), after.assignedDeliveryTeamId());
        addManagementChange(changes, "assignedDeliveryHandler", "배송담당자",
                before.assignedDeliveryHandlerId(), after.assignedDeliveryHandlerId());
        addManagementChange(changes, "deliveryAddress", "배송주소",
                before.deliveryAddress(), after.deliveryAddress());
        addManagementChange(changes, "siteAddress", "현장주소",
                before.siteAddress(), after.siteAddress());

        addManagementChange(changes, "quantity", "수량", before.quantity(), after.quantity());
        addManagementChange(changes, "productCost", "단가", before.productCost(), after.productCost());
        addManagementChange(changes, "supplyPrice", "공급가", before.supplyPrice(), after.supplyPrice());
        addManagementChange(changes, "totalAmount", "총비용", before.totalAmount(), after.totalAmount());
        addManagementChange(changes, "packingCost", "포장비", before.packingCost(), after.packingCost());
        addManagementChange(changes, "deliveryCost", "배송비", before.deliveryCost(), after.deliveryCost());

        addManagementChange(changes, "taskId", "소속 발주 번호", before.taskId(), after.taskId());
        addManagementChange(changes, "requesterCompany", "신청 업체",
                before.requesterCompanyId(), after.requesterCompanyId());
        addManagementChange(changes, "requesterMember", "신청자",
                before.requesterMemberId(), after.requesterMemberId());
        addManagementChange(changes, "ordererName", "주문자명",
                before.ordererName(), after.ordererName());
        addManagementChange(changes, "ordererPhone", "주문자 연락처",
                before.ordererPhone(), after.ordererPhone());

        addManagementChange(changes, "adminMemo", "관리자 남김말",
                before.adminMemo(), after.adminMemo());
        addManagementChange(changes, "dispatchCompleteMessage", "출고완료 메시지",
                before.dispatchCompleteMessage(), after.dispatchCompleteMessage());
        if (!Objects.equals(before.optionJson(),after.optionJson())) {
            try {
                Map<String,String> oldOptions = parseOptionJson(before.optionJson());
                Map<String,String> newOptions = parseOptionJson(after.optionJson());
                Set<String> keys = new java.util.LinkedHashSet<>(oldOptions.keySet());
                keys.addAll(newOptions.keySet());
                for (String key : keys) if (!Objects.equals(oldOptions.get(key),newOptions.get(key))) {
                    changes.add(OrderFieldChangeCommand.of("optionJson", "제품 옵션 · " + key,
                        oldOptions.get(key) == null || oldOptions.get(key).isBlank() ? "미입력" : oldOptions.get(key),
                        newOptions.get(key) == null || newOptions.get(key).isBlank() ? "미입력" : newOptions.get(key)));
                }
            } catch (IllegalArgumentException legacyFormat) {
                addManagementChange(changes,"optionJson","제품 옵션",before.optionJson(),after.optionJson());
            }
        }
        addManagementChange(changes, "productName", "제품명",
                before.orderItemProductName(), after.orderItemProductName());

        if (adminImageChanged) {
            changes.add(OrderFieldChangeCommand.of(
                    "managementImages",
                    "관리자 첨부파일",
                    before.managementImageCount() + "개",
                    after.managementImageCount() + "개 (추가/삭제/교체)",
                    OrderWorkArea.values()
            ));
        }

        return changes;
    }

    /**
     * 관리팀의 발주 수정은 사용자 요구사항상 생산/출고/배송 업무 전체에 영향을 줍니다.
     * 따라서 필드 종류와 관계없이 세 업무영역의 재확인 버전을 함께 증가시킵니다.
     */
    private void addManagementChange(
            List<OrderFieldChangeCommand> changes,
            String fieldKey,
            String fieldLabel,
            Object beforeValue,
            Object afterValue
    ) {
        changes.add(OrderFieldChangeCommand.of(
                fieldKey,
                fieldLabel,
                beforeValue,
                afterValue,
                OrderWorkArea.values()
        ));
    }

    /** Detect intervening edits to the values that this form would submit. */
    public static String transferEditVersion(Order order) {
        Task task = order.getTask();
        String values = ProductionVisibleOrderSnapshot.from(order).toString() + "|" + task.getTotalPrice()
                + "|" + order.getUpdatedAt() + "|" + task.getUpdatedAt();
        return UUID.nameUUIDFromBytes(values.getBytes(StandardCharsets.UTF_8)).toString();
    }

	private record ProductionVisibleOrderSnapshot(
            String statusName,
            String productCategoryId,
            boolean mirrorCuttingProduct,
            String preferredDeliveryDate,
            String deliveryMethodId,
            String assignedDeliveryTeamId,
            String assignedDeliveryHandlerId,
            String deliveryAddress,
            String siteAddress,
            int quantity,
            int productCost,
            int supplyPrice,
            int totalAmount,
            int packingCost,
            int deliveryCost,
            Long taskId,
            String requesterCompanyId,
            String requesterMemberId,
            String ordererName,
            String ordererPhone,
            String adminMemo,
            String dispatchCompleteMessage,
            String optionJson,
            String orderItemProductName,
            int managementImageCount
    ) {
		static ProductionVisibleOrderSnapshot from(Order order) {
			if (order == null) {
				return new ProductionVisibleOrderSnapshot(
                        null, null, false, null, null, null, null, null, null,
                        0, 0, 0, 0, 0, 0, null,
                        null, null, null, null, null, null, null, null, 0
                );
			}

			OrderItem orderItem = order.getOrderItem();
            Task task = order.getTask();
            Member requester = task != null ? task.getRequestedBy() : null;
            Company requesterCompany = requester != null ? requester.getCompany() : null;

			return new ProductionVisibleOrderSnapshot(
                    order.getStatus() != null ? order.getStatus().getLabel() : null,
                    order.getProductCategory() != null
                            ? entityLabel(order.getProductCategory().getId(), order.getProductCategory().getName())
                            : null,
                    order.isMirrorCuttingProduct(),
                    order.getPreferredDeliveryDate() != null ? order.getPreferredDeliveryDate().toString() : null,
                    order.getDeliveryMethod() != null
                            ? entityLabel(order.getDeliveryMethod().getId(), order.getDeliveryMethod().getMethodName())
                            : null,
                    order.getAssignedDeliveryTeam() != null
                            ? entityLabel(order.getAssignedDeliveryTeam().getId(), order.getAssignedDeliveryTeam().getName())
                            : null,
                    order.getAssignedDeliveryHandler() != null
                            ? entityLabel(
                                    order.getAssignedDeliveryHandler().getId(),
                                    firstNonBlank(
                                            order.getAssignedDeliveryHandler().getName(),
                                            order.getAssignedDeliveryHandler().getUsername()
                                    )
                            )
                            : null,
                    join(order.getZipCode(), order.getDoName(), order.getSiName(), order.getGuName(),
                            order.getRoadAddress(), order.getDetailAddress()),
                    join(order.getSiteZipCode(), order.getSiteDoName(), order.getSiteSiName(), order.getSiteGuName(),
                            order.getSiteRoadAddress(), order.getSiteDetailAddress()),
                    order.getQuantity(),
                    order.getProductCost(),
                    order.getSupplyPrice(),
                    order.getTotalAmount(),
                    order.getPackingCost(),
                    order.getDeliveryCost(),
                    task == null ? null : task.getId(),
                    requesterCompany != null
                            ? entityLabel(requesterCompany.getId(), requesterCompany.getCompanyName())
                            : null,
                    requester != null
                            ? entityLabel(requester.getId(), firstNonBlank(requester.getName(), requester.getUsername()))
                            : null,
                    normalize(order.getOrdererName()),
                    normalize(order.getOrdererPhone()),
                    normalize(order.getAdminMemo()),
                    normalize(order.getDispatchCompleteMessage()),
                    orderItem != null ? normalize(orderItem.getOptionJson()) : null,
                    orderItem != null ? normalize(orderItem.getProductName()) : null,
                    order.getAdminUploadedImages() != null ? order.getAdminUploadedImages().size() : 0
            );
		}

        private static String firstNonBlank(String... values) {
            if (values == null) return null;
            for (String value : values) {
                String normalized = normalize(value);
                if (normalized != null) return normalized;
            }
            return null;
        }

        private static String entityLabel(Object id, String label) {
            String normalizedLabel = normalize(label);
            if (id == null) {
                return normalizedLabel;
            }
            return normalizedLabel == null ? String.valueOf(id) : id + " / " + normalizedLabel;
        }

		private static String join(String... values) {
			if (values == null) {
				return null;
			}
			String joined = java.util.Arrays.stream(values).map(ProductionVisibleOrderSnapshot::normalize)
					.filter(Objects::nonNull).collect(java.util.stream.Collectors.joining(" "));
			return joined.isBlank() ? null : joined;
		}

		private static String normalize(String value) {
			if (value == null) {
				return null;
			}
			String trimmed = value.trim();
			return trimmed.isEmpty() ? null : trimmed;
		}
	}

	private Optional<Long> normalizeId(Optional<Long> id) {
		if (id == null || id.isEmpty()) {
			return Optional.empty();
		}

		Long value = id.get();
		if (value == null || value <= 0) {
			return Optional.empty();
		}

		return Optional.of(value);
	}

	private boolean isSiteDeliveryMethod(Order order) {
		String methodName = getDeliveryMethodName(order)
				.map(V2DeliveryMethodAssignmentPolicy::normalize)
				.orElse("");
		String siteMethodName = V2DeliveryMethodAssignmentPolicy.normalize(SITE_DELIVERY_METHOD_NAME);
		return !methodName.isBlank() && methodName.contains(siteMethodName);
	}

	private boolean isDeliveryHandlerRequired(Order order) {
		return order != null && V2DeliveryMethodAssignmentPolicy.requiresHandler(order.getDeliveryMethod());
	}

	private Optional<String> getDeliveryMethodName(Order order) {
		if (order == null || order.getDeliveryMethod() == null) {
			return Optional.empty();
		}
		return Optional.ofNullable(normalizeNullableText(order.getDeliveryMethod().getMethodName()));
	}

	private boolean isRealOrderProductCategory(TeamCategory category) {
		if (category == null || category.getTeam() == null || category.getName() == null) {
			return false;
		}
		return Objects.equals(PRODUCTION_TEAM_ID, category.getTeam().getId())
				&& REAL_ORDER_PRODUCT_CATEGORY_NAMES.contains(category.getName().trim());
	}

	private MoneySnapshot normalizeMoney(int productCost, int quantity, int supplyPrice, int totalAmount) {
		int normalizedProductCost = Math.max(0, productCost);

		/*
		 * 수량은 반품·회수 오더를 위해 음수를 허용합니다.
		 * 금액 자동 보정은 기존과 동일하게 양수 수량일 때만 수행하고,
		 * 입력된 음수 수량 자체는 Order와 OrderItem에 그대로 저장합니다.
		 */
		int normalizedQuantity = quantity;

		int normalizedSupplyPrice = Math.max(0, supplyPrice);
		int normalizedTotalAmount = Math.max(0, totalAmount);

		if (normalizedSupplyPrice == 0 && normalizedProductCost > 0 && normalizedQuantity > 0) {
			normalizedSupplyPrice = normalizedProductCost * normalizedQuantity;
		}
		if (normalizedSupplyPrice == 0 && normalizedTotalAmount > 0) {
			normalizedSupplyPrice = Math.round(normalizedTotalAmount / 1.1f);
		}
		if (normalizedProductCost == 0 && normalizedSupplyPrice > 0 && normalizedQuantity > 0) {
			normalizedProductCost = Math.round((float) normalizedSupplyPrice / normalizedQuantity);
		}
		if (normalizedQuantity == 0 && normalizedProductCost > 0 && normalizedSupplyPrice > 0) {
			normalizedQuantity = Math.max(1, Math.round((float) normalizedSupplyPrice / normalizedProductCost));
		}
		if (normalizedTotalAmount == 0 && normalizedSupplyPrice > 0) {
			normalizedTotalAmount = Math.round(normalizedSupplyPrice * 1.1f);
		}
		if (normalizedSupplyPrice == 0 && normalizedProductCost > 0 && normalizedQuantity > 0) {
			normalizedSupplyPrice = normalizedProductCost * normalizedQuantity;
			normalizedTotalAmount = Math.round(normalizedSupplyPrice * 1.1f);
		}

		return new MoneySnapshot(nonNegative(normalizedProductCost, "단가"), normalizedQuantity,
				nonNegative(normalizedSupplyPrice, "공급가"), nonNegative(normalizedTotalAmount, "총비용"));
	}

	private int nonNegative(int value, String label) {
		if (value < 0) {
			throw new IllegalArgumentException(label + "는 0보다 작을 수 없습니다.");
		}
		return value;
	}

	private OrderStatus parseOrderStatus(String statusStr) {
		if (statusStr == null || statusStr.isBlank()) {
			throw new IllegalArgumentException("발주상태 값이 비어 있습니다.");
		}

		try {
			return OrderStatus.valueOf(statusStr);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("올바르지 않은 발주상태입니다. status=" + statusStr, e);
		}
	}

	private String resolveSubmittedAddressValue(
			String submittedValue,
			String currentValue,
			boolean explicitAddressValues
	) {
		String normalizedSubmittedValue = normalizeNullableText(submittedValue);

		if (explicitAddressValues) {
			return normalizedSubmittedValue;
		}

		return normalizedSubmittedValue != null
				? normalizedSubmittedValue
				: normalizeNullableText(currentValue);
	}

	private void updateRequesterIfNeeded(Order order, Optional<Long> companyId, Optional<Long> requesterMemberId) {
		Optional<Long> normalizedCompanyId = normalizeId(companyId);
		Optional<Long> normalizedRequesterMemberId = normalizeId(requesterMemberId);

		Member newRequester = null;

		if (normalizedRequesterMemberId.isPresent()) {
			Long requesterId = normalizedRequesterMemberId.get();

			newRequester = memberRepository.findById(requesterId)
					.orElseThrow(() -> new IllegalArgumentException("Invalid requesterMemberId. id=" + requesterId));

			if (newRequester.getCompany() == null || order.getTask().getRequestedBy() == null
                    || order.getTask().getRequestedBy().getCompany() == null
                    || !Objects.equals(newRequester.getCompany().getId(), order.getTask().getRequestedBy().getCompany().getId())) {
                throw new IllegalArgumentException("다른 업체의 신청자를 지정하려면 업체 변경을 먼저 적용해 주세요.");
            }
            if (normalizedCompanyId.isPresent()) {
                Long selectedCompanyId = normalizedCompanyId.get();

				Company selectedCompany = companyRepository.findById(selectedCompanyId)
						.orElseThrow(() -> new IllegalArgumentException("Invalid companyId. id=" + selectedCompanyId));

				if (newRequester.getCompany() == null
						|| !Objects.equals(newRequester.getCompany().getId(), selectedCompany.getId())) {
					throw new IllegalStateException("선택한 멤버가 해당 대리점에 소속되어 있지 않습니다.");
				}
			}

		} else if (normalizedCompanyId.isPresent()) {
			Long selectedCompanyId = normalizedCompanyId.get();

			Company selectedCompany = companyRepository.findById(selectedCompanyId)
					.orElseThrow(() -> new IllegalArgumentException("Invalid companyId. id=" + selectedCompanyId));

			newRequester = findRepresentativeMember(selectedCompany).orElseThrow(() -> new IllegalStateException(
					"선택한 대리점에 대표회원이 없어 신청자를 자동 지정할 수 없습니다. 대리점 상세에서 대표회원(CUSTOMER_REPRESENTATIVE)을 먼저 등록해 주세요."));
		}

		if (newRequester == null) {
			return;
		}

		Task task = order.getTask();
		if (task == null) {
			throw new IllegalStateException("Order에 Task가 존재하지 않습니다. orderId=" + order.getId());
		}

		task.setRequestedBy(newRequester);
		task.setUpdatedAt(LocalDateTime.now());
		taskRepository.save(task);
	}

	private Optional<Member> findRepresentativeMember(Company company) {
		if (company == null || company.getId() == null) {
			return Optional.empty();
		}

		return memberRepository.findTransferRepresentative(company.getId(), MemberRole.CUSTOMER_REPRESENTATIVE,
                PageRequest.of(0, 1)).stream().findFirst();
	}

	private void updateOrderItemOptionJson(Order order, String submittedOptionJson) {
		OrderItem orderItem = order.getOrderItem();

		if (orderItem == null) {
			if (submittedOptionJson == null || submittedOptionJson.isBlank()) {
				return;
			}
			throw new IllegalStateException("OrderItem이 없어 옵션을 수정할 수 없습니다. orderId=" + order.getId());
		}

		LinkedHashMap<String, String> originalMap = parseOptionJson(orderItem.getOptionJson());
		LinkedHashMap<String, String> submittedMap = parseOptionJson(submittedOptionJson);

		if (submittedMap.isEmpty() && (submittedOptionJson == null || submittedOptionJson.isBlank())) {
			return;
		}

		LinkedHashMap<String, String> mergedMap = new LinkedHashMap<>();

		/*
		 * 기존 optionJson의 키 순서를 기준으로 병합합니다.
		 *
		 * - 카테고리/제품시리즈/제품시리즈ID는 화면에서 수정할 수 없는 고정 연동값입니다.
		 * - 제품시리즈ID는 선택값이므로 기존 값이 없거나 공백이면 저장을 막지 않고 키 자체를 생략합니다.
		 * - 제품명/사이즈/색상은 삭제할 수 없지만 값은 수정할 수 있습니다.
		 * - 그 외 옵션은 화면에서 삭제된 경우 실제 JSON에서도 제거합니다.
		 */
		for (Map.Entry<String, String> originalEntry : originalMap.entrySet()) {
			String key = normalizeNullableText(originalEntry.getKey());
			if (key == null) {
				continue;
			}

			String originalValue = normalizeNullableText(originalEntry.getValue());

			if (OPTION_VALUE_FIXED_KEYS.contains(key)) {
				if (OPTION_OPTIONAL_FIXED_KEYS.contains(key)) {
					if (originalValue != null) {
						mergedMap.put(key, originalValue);
					}
					continue;
				}

				if (originalValue == null) {
					throw new IllegalArgumentException(key + " 값은 비울 수 없습니다.");
				}

				mergedMap.put(key, originalValue);
				continue;
			}

			if (OPTION_DELETE_BLOCKED_KEYS.contains(key)) {
				String value = submittedMap.containsKey(key)
						? normalizeNullableText(submittedMap.get(key))
						: originalValue;

				if (value == null && !Set.of("색상", "사이즈", "규격").contains(key)) {
					throw new IllegalArgumentException(key + " 값은 비울 수 없습니다.");
				}

				mergedMap.put(key, value == null ? "" : value);
				continue;
			}

			if (submittedMap.containsKey(key)) {
				String value = normalizeNullableText(submittedMap.get(key));
				if (value == null && !Set.of("색상", "사이즈", "규격").contains(key)) {
					throw new IllegalArgumentException(key + " 값은 비울 수 없습니다.");
				}
				mergedMap.put(key, value == null ? "" : value);
			}
		}

		/*
		 * 기존 JSON에 없던 일반 옵션이 제출된 경우에는 추가합니다.
		 * 고정 연동키는 클라이언트 변조로 새로 만들거나 변경할 수 없도록 무시합니다.
		 * 특히 제품시리즈ID가 없는 규격제품에 임의 ID가 주입되는 것도 차단합니다.
		 */
		for (Map.Entry<String, String> submittedEntry : submittedMap.entrySet()) {
			String key = normalizeNullableText(submittedEntry.getKey());

			if (key == null || mergedMap.containsKey(key)) {
				continue;
			}

			if (OPTION_VALUE_FIXED_KEYS.contains(key)) {
				continue;
			}

			String value = normalizeNullableText(submittedEntry.getValue());
			if (value == null && !Set.of("색상", "사이즈", "규격").contains(key)) {
				throw new IllegalArgumentException(key + " 값은 비울 수 없습니다.");
			}

			mergedMap.put(key, value == null ? "" : value);
		}

		LinkedHashMap<String, String> normalizedMap = normalizeOptionSequence(mergedMap);

		try {
			orderItem.setOptionJson(objectMapper.writeValueAsString(normalizedMap));
            String productName = normalizedMap.get("제품명");
            if (productName != null && !productName.isBlank()) {
                orderItem.setProductName(productName.trim());
            }

			String color = normalizedMap.get("색상");
			if (color != null) {
				orderItem.setProductionColor(color.trim());
			}

			String size = normalizedMap.getOrDefault("사이즈", normalizedMap.get("규격"));
			if (size != null) {
				orderItem.setProductionSize(size.trim());
			}

		} catch (Exception e) {
			throw new IllegalArgumentException("옵션 JSON 저장 중 오류가 발생했습니다.", e);
		}
	}

	private LinkedHashMap<String, String> parseOptionJson(String optionJson) {
		if (optionJson == null || optionJson.isBlank()) {
			return new LinkedHashMap<>();
		}

		try {
			LinkedHashMap<String, String> parsed = objectMapper.readValue(optionJson,
					new TypeReference<LinkedHashMap<String, String>>() {
					});
			return parsed != null ? parsed : new LinkedHashMap<>();
		} catch (Exception e) {
			throw new IllegalArgumentException("옵션 JSON을 파싱할 수 없습니다.", e);
		}
	}

	private LinkedHashMap<String, String> normalizeOptionSequence(LinkedHashMap<String, String> sourceMap) {
		LinkedHashMap<String, String> normalized = new LinkedHashMap<>();
		List<String> optionValues = new ArrayList<>();
		boolean hasBaseOptionKey = sourceMap.containsKey("옵션");

		for (Map.Entry<String, String> entry : sourceMap.entrySet()) {
			String key = entry.getKey();
			String value = entry.getValue();

			if (isOptionSequenceKey(key)) {
				optionValues.add(value);
			} else {
				normalized.put(key, value);
			}
		}

		for (int i = 0; i < optionValues.size(); i++) {
			String key = hasBaseOptionKey ? (i == 0 ? "옵션" : "옵션" + (i + 1)) : "옵션" + (i + 1);
			normalized.put(key, optionValues.get(i));
		}

		return normalized;
	}

	private boolean isOptionSequenceKey(String key) {
		if (key == null) {
			return false;
		}
		return key.matches("^옵션\\d*$");
	}

	private void deleteAdminImages(Order order, List<Long> deleteAdminImageIds) {
		if (order == null || deleteAdminImageIds == null || deleteAdminImageIds.isEmpty()) {
			return;
		}

		Long orderId = order.getId();

		for (Long imageId : deleteAdminImageIds) {
			if (imageId == null) {
				continue;
			}

			OrderImage image = orderImageRepository
					.findByIdAndOrder_IdAndTypeIgnoreCase(imageId, orderId, ADMIN_IMAGE_TYPE).orElse(null);

			if (image == null) {
				continue;
			}

            Path oldFile = resolveImageFilePath(image);
            if(oldFile!=null)com.dev.HiddenBATHAuto.orderv2.V2Files.check(uploadRootPath,oldFile);
            if (oldFile != null) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCommit() { deleteDetachedImage(oldFile); }
                });
            }

			if (order.getOrderImages() != null) {
				order.getOrderImages().removeIf(
						orderImage -> orderImage != null && Objects.equals(orderImage.getId(), image.getId()));
			}

			orderImageRepository.delete(image);
		}
	}

	private void deleteDetachedImage(Path path) {
        try {
            Files.deleteIfExists(com.dev.HiddenBATHAuto.orderv2.V2Files.check(uploadRootPath,path));
        } catch (IOException | IllegalArgumentException ex) {
            log.warn("연결 해제된 관리자 이미지 정리에 실패했습니다. 파일={}", path, ex);
        }
    }

    private Path resolveImageFilePath(OrderImage image) {
		if (image == null) {
			return null;
		}

		if (image.getPath() != null && !image.getPath().isBlank()) {
			return Paths.get(image.getPath()).normalize();
		}

		String url = image.getUrl();
		if (url == null || url.isBlank()) {
			return null;
		}

		String prefix = "/upload/";
		if (!url.startsWith(prefix)) {
			return null;
		}

		String relativePath = url.substring(prefix.length());
		if (relativePath.isBlank()) {
			return null;
		}

		return Paths.get(uploadRootPath, relativePath).normalize();
	}

	private void saveAdminImages(Order order, List<MultipartFile> files) {
		if (order == null || files == null || files.isEmpty()) {
			return;
		}

		List<MultipartFile> validFiles = files.stream().filter(file -> file != null && !file.isEmpty()).toList();

		if (validFiles.isEmpty()) {
			return;
		}

		Long memberId = resolveRequesterMemberId(order);
		LocalDate today = LocalDate.now();
		String dateFolder = today.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));

		Path saveDir = Paths.get(uploadRootPath, "order-v2", "order", String.valueOf(memberId), dateFolder, "admin");

		try {
			com.dev.HiddenBATHAuto.orderv2.V2Files.check(uploadRootPath,saveDir);
            Files.createDirectories(saveDir);
			List<OrderImage> imageEntities = new ArrayList<>();

			for (MultipartFile file : validFiles) {
				String originalFilename = file.getOriginalFilename();
				String ext = getFileExtension(originalFilename);
				String uuidFileName = UUID.randomUUID() + (ext != null ? "." + ext : "");
				Path savedPath = com.dev.HiddenBATHAuto.orderv2.V2Files.check(uploadRootPath,saveDir.resolve(uuidFileName));

				TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status == STATUS_ROLLED_BACK) deleteDetachedImage(savedPath);
                    }
                });
                try (InputStream stream = file.getInputStream()) {
                    Files.copy(stream, savedPath);
                }

				String urlPath = "/upload/order-v2/order/" + memberId + "/" + dateFolder + "/admin/" + uuidFileName;

				OrderImage image = new OrderImage();
				image.setOrder(order);
				image.setFilename(originalFilename);
				image.setUrl(urlPath);
				image.setType(ADMIN_IMAGE_TYPE);
				image.setPath(savedPath.toString());
				image.setUploadedAt(LocalDateTime.now());

				imageEntities.add(image);
			}

			if (!imageEntities.isEmpty()) {
				orderImageRepository.saveAll(imageEntities);

				if (order.getOrderImages() != null) {
					order.getOrderImages().addAll(imageEntities);
				}
			}

		} catch (IOException e) {
			throw new RuntimeException("관리자 이미지 저장 중 오류가 발생했습니다.", e);
		}
	}

	private Long resolveRequesterMemberId(Order order) {
		if (order.getTask() == null) {
			throw new IllegalStateException("Order에 Task가 존재하지 않아 이미지 저장 경로를 만들 수 없습니다.");
		}
		if (order.getTask().getRequestedBy() == null) {
			throw new IllegalStateException("Task에 requestedBy가 없어 이미지 저장 경로를 만들 수 없습니다.");
		}
		return order.getTask().getRequestedBy().getId();
	}

	private String getFileExtension(String filename) {
		if (filename == null || filename.isBlank() || !filename.contains(".")) {
			return null;
		}
		String ext = filename.substring(filename.lastIndexOf('.') + 1).trim();
		if (ext.isBlank()) {
			return null;
		}
		return ext.toLowerCase();
	}

	private record MoneySnapshot(int productCost, int quantity, int supplyPrice, int totalAmount) {
	}
}
