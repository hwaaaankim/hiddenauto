package com.dev.HiddenBATHAuto.controller.api;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderAdminRequestDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderAdminRequestResponse;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.service.ordernotification.V2OrderAdminRequestService;

import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequestMapping("/api/internal/v2/orders")
@RequiredArgsConstructor
public class V2OrderAdminRequestController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;


    private final V2OrderAdminRequestService adminRequestService;

    @PostMapping("/{orderId}/admin-request")
    public ResponseEntity<OrderAdminRequestResponse> requestAdmin(
            @AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable Long orderId,
            @RequestBody(required = false) OrderAdminRequestDto request
    ) {
        return ResponseEntity.ok(adminRequestService.request(
                orderId,
                principal != null ? v2Identity.member(principal) : null,
                request
        ));
    }
}
