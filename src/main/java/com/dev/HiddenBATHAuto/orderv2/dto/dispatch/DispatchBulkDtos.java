package com.dev.HiddenBATHAuto.orderv2.dto.dispatch;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderRowDto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

public final class DispatchBulkDtos {

    private DispatchBulkDtos() {
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkHandlerChangePreviewRequest {
        @Builder.Default
        private List<Long> orderIds = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkHandlerChangePreviewResponse {
        private int requestedCount;
        private int changeableCount;
        private int excludedCount;
        private int blockingCount;
        private boolean exclusionConfirmationRequired;

        @Builder.Default
        private List<BulkOrderInfoDto> changeableOrders = new ArrayList<>();

        @Builder.Default
        private List<BulkOrderInfoDto> excludedOrders = new ArrayList<>();

        @Builder.Default
        private List<BulkOrderInfoDto> blockingOrders = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkHandlerChangeRequest {
        @Builder.Default
        private List<Long> orderIds = new ArrayList<>();

        private Long deliveryHandlerId;
        private boolean excludeUnavailable;

        /** 미리보기에서 사용자가 제외 진행을 확인한 주문 ID */
        @Builder.Default
        private List<Long> acknowledgedExcludedOrderIds = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkHandlerChangeResponse {
        private int requestedCount;
        private int updatedCount;
        private int excludedCount;

        @Builder.Default
        private List<Long> updatedOrderIds = new ArrayList<>();

        @Builder.Default
        private List<Long> excludedOrderIds = new ArrayList<>();

        @Builder.Default
        private List<DispatchOrderRowDto> updatedRows = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkDeliveryMethodPreviewRequest {
        @Builder.Default
        private List<Long> orderIds = new ArrayList<>();

        private Long deliveryMethodId;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkDeliveryMethodPreviewResponse {
        private int requestedCount;
        private int assignmentRequiredCount;
        private int assignmentRemovalCount;
        private int preservedAssignmentCount;
        private int blockingCount;
        private boolean assignmentRemovalConfirmationRequired;
        private DeliveryMethodOptionDto targetMethod;

        @Builder.Default
        private List<BulkOrderInfoDto> assignmentRequiredOrders = new ArrayList<>();

        @Builder.Default
        private List<BulkOrderInfoDto> assignmentRemovalOrders = new ArrayList<>();

        @Builder.Default
        private List<BulkOrderInfoDto> preservedAssignmentOrders = new ArrayList<>();

        @Builder.Default
        private List<BulkOrderInfoDto> blockingOrders = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkDeliveryMethodChangeRequest {
        @Builder.Default
        private List<Long> orderIds = new ArrayList<>();

        private Long deliveryMethodId;

        @Builder.Default
        private List<OrderHandlerAssignmentDto> assignments = new ArrayList<>();

        private boolean confirmAssignmentRemoval;

        /** 미리보기에서 사용자가 배정업무 삭제를 확인한 주문 ID */
        @Builder.Default
        private List<Long> acknowledgedAssignmentRemovalOrderIds = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkDeliveryMethodChangeResponse {
        private int requestedCount;
        private int updatedCount;
        private int assignmentCreatedCount;
        private int assignmentRemovedCount;
        private int assignmentPreservedCount;

        @Builder.Default
        private List<Long> updatedOrderIds = new ArrayList<>();

        @Builder.Default
        private List<DispatchOrderRowDto> updatedRows = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class OrderHandlerAssignmentDto {
        private Long orderId;
        private Long deliveryHandlerId;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class DeliveryMethodOptionDto {
        private Long id;
        private String methodName;
        private String methodGroup;
        private boolean handlerRequired;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BulkOrderInfoDto {
        private Long orderId;
        private String companyName;
        private String productName;
        private String deliveryMethodName;
        private Long deliveryHandlerId;
        private String deliveryHandlerName;
        private LocalDate deliveryDate;
        private String reason;
    }

    /** 통합 발주관리 모달을 열 때 선택 주문의 최신 저장값을 다시 읽기 위한 요청입니다. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class OrderManagementPreviewRequest {
        @Builder.Default
        private List<Long> orderIds = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    public static class DirectDeliveryPreviewRequest {
        private List<Long> orderIds = new ArrayList<>();
        /** Both manual shipping and company-direct shipping use this common date. */
        private LocalDate preferredDeliveryDate;
    }

    @Data
    @NoArgsConstructor
    public static class RegionHandlerMatchRequest {
        private Long deliveryMethodId;
        private String zipCode;
        private String roadAddress;
        private String doName;
        private String siName;
        private String guName;
    }

    public record RegionHandlerMatchResponse(Long deliveryHandlerId, String deliveryHandlerName, String message) {}

    @Data
    @NoArgsConstructor
    public static class DirectDeliveryPreviewRow {
        private Long orderId;
        private Long deliveryMethodId;
        private Long deliveryHandlerId;
        private String deliveryHandlerName;
        private String companyName;
        private String zipCode;
        private String doName;
        private String siName;
        private String guName;
        private String roadAddress;
        private String jibunAddress;
        private String detailAddress;
        private boolean applicable;
        private String message;
    }

    /**
     * 통합 발주관리 저장 요청입니다. items 전체 검증이 끝난 뒤에만 한 트랜잭션으로 반영됩니다.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class OrderManagementSaveRequest {
        @Builder.Default
        private List<OrderManagementItemDto> items = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    // Compatibility for already-open admin pages: this is UI-only state.
    // Keep strict handling for every other unknown field and use the named address flags.
    @JsonIgnoreProperties(value = {"searched"})
    public static class OrderManagementItemDto {
        private Long orderId;
        private Long deliveryMethodId;
        private Long deliveryHandlerId;
        private Integer deliveryCost;
        private boolean dispatchComplete;
        /** 관리자 일괄변경만 사용. null이면 기존 출고일 유지. */
        private LocalDate preferredDeliveryDate;
        private String expectedUpdatedAt;
        private String jibunAddress;
        private String siteJibunAddress;

        /** True means method/handler/cost/status only: reuse the locked order's actual destination.
         * Null retains compatibility with older dispatch clients. */
        private Boolean keepDeliveryAddress;

        private String zipCode;
        private String doName;
        private String siName;
        private String guName;
        private String roadAddress;
        private String detailAddress;
        private boolean generalAddressSearched;

        private String siteZipCode;
        private String siteDoName;
        private String siteSiName;
        private String siteGuName;
        private String siteRoadAddress;
        private String siteDetailAddress;
        private boolean siteAddressSearched;

        private String ordererName;
        private String ordererPhone;
        /** null preserves existing memo; an empty string explicitly clears it. ADMIN only. */
        private String adminMemo;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class OrderManagementSaveResponse {
        private int requestedCount;
        private int updatedCount;

        @Builder.Default
        private List<Long> updatedOrderIds = new ArrayList<>();

        @Builder.Default
        private List<DispatchOrderRowDto> updatedRows = new ArrayList<>();
    }
}
