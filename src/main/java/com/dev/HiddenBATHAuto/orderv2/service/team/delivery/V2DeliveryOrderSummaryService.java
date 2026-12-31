package com.dev.HiddenBATHAuto.orderv2.service.team.delivery;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dev.HiddenBATHAuto.orderv2.dto.delivery.DeliveryOrderSummaryRes;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.task.DeliveryOrderIndex;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderImage;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2DeliveryOrderIndexRepository;
import com.dev.HiddenBATHAuto.orderv2.utils.V2DeliveryProductDisplayUtil;

import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@Transactional(transactionManager="v2Tx", readOnly = true)
@RequiredArgsConstructor
public class V2DeliveryOrderSummaryService {
    private final com.dev.HiddenBATHAuto.orderv2.V2ProductionText productionText;

    private final V2DeliveryOrderIndexRepository deliveryOrderIndexRepository;

    public DeliveryOrderSummaryRes getSummary(Long handlerId, Long orderId) {

        DeliveryOrderIndex doi = deliveryOrderIndexRepository.findByOrder_Id(orderId)
                .orElseThrow(() -> new IllegalArgumentException("배송 인덱스에 없는 주문입니다."));

        if (doi.getDeliveryHandler() == null || doi.getDeliveryHandler().getId() == null
                || !doi.getDeliveryHandler().getId().equals(handlerId)) {
            throw new AccessDeniedException("담당자 불일치");
        }

        Order order = doi.getOrder();

        if (order == null) {
            throw new IllegalArgumentException("주문 정보가 없습니다.");
        }

        Task task = order.getTask();
        Member requester = (task != null ? task.getRequestedBy() : null);
        Company company = (requester != null ? requester.getCompany() : null);

        String companyName = (company != null ? safe(company.getCompanyName()) : "-");
        String requesterName = (requester != null ? safe(requester.getName()) : "-");

        // 업체 연락처
        String contact = "-";

        if (requester != null) {
            String p1 = safe(requester.getPhone());
            String p2 = safe(requester.getTelephone());
            contact = !isBlank(p1) ? p1 : (!isBlank(p2) ? p2 : "-");
        }

        // 업체 주소
        String companyAddr = "-";

        if (company != null) {
            String zip = safe(company.getZipCode());
            String road = safe(company.getRoadAddress());
            String detail = safe(company.getDetailAddress());

            StringBuilder sb = new StringBuilder();

            if (!isBlank(zip)) {
                sb.append("(").append(zip).append(") ");
            }

            if (!isBlank(road)) {
                sb.append(road);
            }

            if (!isBlank(detail)) {
                sb.append(" ").append(detail);
            }

            companyAddr = sb.length() == 0 ? "-" : sb.toString().trim();
        }

        // 배송지 주소: 현장배송은 site 주소 우선, 그 외는 기본 배송주소
        String orderAddr = resolveDeliveryAddress(order);

        // 주문자 연락처
        String ordererPhone = blankToDash(order.getOrdererPhone());

        // 제품 내용: 리스트와 동일한 배송 전용 표시 기준 사용
        V2DeliveryProductDisplayUtil.enrich(order,productionText.managementJson(order));
        String productText = V2DeliveryProductDisplayUtil.buildModalProductText(order,productionText.managementJson(order));

        String status = (order.getStatus() != null ? order.getStatus().name() : "-");
        String statusLabel = (order.getStatus() != null ? safe(order.getStatus().getLabel()) : "-");

        // 완료처리에 사용한 이미지(배송 증빙 이미지) URL 목록
        List<String> deliveryImageUrls = List.of();

        if (order.getOrderImages() != null) {
            deliveryImageUrls = order.getDeliveryImages().stream()
                    .map(OrderImage::getUrl)
                    .filter(u -> u != null && !u.trim().isEmpty())
                    .collect(Collectors.toList());
        }

        return DeliveryOrderSummaryRes.builder()
                .orderId(order.getId())
                .companyName(blankToDash(companyName))
                .requesterName(blankToDash(requesterName))
                .companyContact(blankToDash(contact))
                .companyAddress(blankToDash(companyAddr))
                .orderAddress(blankToDash(orderAddr))
                .ordererPhone(ordererPhone)
                .productText(blankToDash(productText))
                .status(status)
                .statusLabel(statusLabel)
                .deliveryImageUrls(deliveryImageUrls)
                .build();
    }

    private String resolveDeliveryAddress(Order order) {
        if (order == null) {
            return "-";
        }

        return order.getActualDeliveryAddressDisplay();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String blankToDash(String s) {
        return isBlank(s) ? "-" : s.trim();
    }
}
