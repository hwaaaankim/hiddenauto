package com.dev.HiddenBATHAuto.controller.api;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dev.HiddenBATHAuto.orderv2.dto.nonStandardList.NonStandardOrderDeleteRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.nonStandardList.NonStandardOrderDeleteResponse;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.service.nonstandard.V2NonStandardTaskBulkDeleteService;

import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequestMapping("/management/v2/api/non-standard-task")
@RequiredArgsConstructor
@Validated
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGEMENT')")
public class V2NonStandardTaskBulkDeleteApiController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;


    private final V2NonStandardTaskBulkDeleteService nonStandardTaskBulkDeleteService;

    @PostMapping("/delete-tasks")
    public ResponseEntity<NonStandardOrderDeleteResponse> deleteTasks(
            @RequestBody NonStandardOrderDeleteRequest request,
            @AuthenticationPrincipal PrincipalDetails principal
    ) {
        try {
            NonStandardOrderDeleteResponse response =
                    nonStandardTaskBulkDeleteService.deleteTasksByOrderIds(
                            request.getOrderIds(), principal != null ? v2Identity.member(principal) : null
                    );
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(NonStandardOrderDeleteResponse.fail(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(NonStandardOrderDeleteResponse.fail("태스크 삭제 중 오류가 발생했습니다."));
        }
    }

    @PostMapping("/delete-orders")
    public ResponseEntity<NonStandardOrderDeleteResponse> deleteOrders(
            @RequestBody NonStandardOrderDeleteRequest request,
            @AuthenticationPrincipal PrincipalDetails principal
    ) {
        try {
            NonStandardOrderDeleteResponse response =
                    nonStandardTaskBulkDeleteService.deleteOrdersByOrderIds(
                            request.getOrderIds(), principal != null ? v2Identity.member(principal) : null
                    );
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(NonStandardOrderDeleteResponse.fail(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(NonStandardOrderDeleteResponse.fail("주문 삭제 중 오류가 발생했습니다."));
        }
    }
}