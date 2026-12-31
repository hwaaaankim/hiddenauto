package com.dev.HiddenBATHAuto.controller.api;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderImportantNotificationBatchDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationConfirmImportantRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationItemDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationPageDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationReadLoadedRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationSummaryDto;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationCategory;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.service.ordernotification.V2OrderNotificationService;

import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequestMapping("/api/internal/v2/order-notifications")
@RequiredArgsConstructor
public class V2OrderNotificationController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;


    private final V2OrderNotificationService notificationService;

    @GetMapping("/summary")
    public OrderNotificationSummaryDto summary(@AuthenticationPrincipal PrincipalDetails principal) {
        return notificationService.getSummary(principal != null ? v2Identity.member(principal) : null);
    }

    @GetMapping
    public OrderNotificationPageDto list(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestParam(required = false) OrderNotificationCategory category,
            @RequestParam(defaultValue = "false") boolean importantOnly,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "50") int size
    ) {
        return notificationService.getNotifications(
                principal != null ? v2Identity.member(principal) : null,
                category,
                importantOnly,
                cursor,
                size
        );
    }

    @GetMapping("/important/pending")
    public OrderImportantNotificationBatchDto pendingImportant(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestParam(defaultValue = "100") int size
    ) {
        return notificationService.getPendingImportantNotifications(
                principal != null ? v2Identity.member(principal) : null,
                size
        );
    }

    @PostMapping("/important/confirm-loaded")
    public ResponseEntity<Map<String, Object>> confirmImportantLoaded(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody(required = false) OrderNotificationConfirmImportantRequest request
    ) {
        int updatedCount = notificationService.confirmImportant(
                principal != null ? v2Identity.member(principal) : null,
                request != null ? request.getNotificationIds() : null
        );
        return ResponseEntity.ok(Map.of(
                "success", true,
                "updatedCount", updatedCount
        ));
    }

    @PostMapping("/{notificationId}/read")
    public OrderNotificationItemDto read(
            @AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable Long notificationId
    ) {
        return notificationService.markRead(
                principal != null ? v2Identity.member(principal) : null,
                notificationId
        );
    }

    @PostMapping("/read-loaded")
    public ResponseEntity<Map<String, Object>> readLoaded(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody(required = false) OrderNotificationReadLoadedRequest request
    ) {
        int updatedCount = notificationService.markLoadedRead(
                principal != null ? v2Identity.member(principal) : null,
                request != null ? request.getNotificationIds() : null
        );
        return ResponseEntity.ok(Map.of(
                "success", true,
                "updatedCount", updatedCount
        ));
    }
}
