package com.dev.HiddenBATHAuto.orderv2.service.ordernotification;


import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationItemDto;

import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.notification.OrderNotification;
import com.dev.HiddenBATHAuto.orderv2.repository.notification.V2OrderNotificationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
public class V2OrderNotificationDeliveryService {

    private final V2OrderNotificationRepository notificationRepository;
    private final V2OrderNotificationService notificationService;
    private final V2OrderSocket webSocketHandler;
    private final ObjectMapper objectMapper;

    @Transactional(transactionManager="v2Tx", propagation = Propagation.REQUIRES_NEW)
    public void deliver(Long notificationId) {
        OrderNotification notification = notificationRepository.findDeliveryTargetById(notificationId)
                .orElse(null);
        if (notification == null) return;

        if (notification.isWebEnabled() || notification.isImportantEnabled()) {
            sendWebSocket(notification);
        }
        // No external delivery from DEV.
    }

    private void sendWebSocket(OrderNotification notification) {
        try {
            OrderNotificationItemDto dto = notificationService.toDto(notification);
            String payload = objectMapper.writeValueAsString(new SocketEnvelope("ORDER_NOTIFICATION_CREATED", dto));
            webSocketHandler.sendToUsername(notification.getRecipient().getUsername(), payload);
        } catch (Exception e) {
            // 실시간 전송 실패가 DB 변경/웹 알림 저장을 되돌리면 안 되며 콘솔에는 짧은 원인만 남깁니다.
            log.warn("웹 알림 전송 실패 - 알림ID={}, 수신자={}, 사유={}",
                    notification.getId(), recipientLabel(notification), shortReason(e));
        }
    }

    private String recipientLabel(OrderNotification notification) {
        Member member = notification != null ? notification.getRecipient() : null;
        if (member == null) return "알 수 없음";
        String name = normalize(member.getName());
        String username = normalize(member.getUsername());
        String display = name != null ? name : username != null ? username : "이름 없음";
        return display + "(id=" + member.getId() + (username != null ? ", username=" + username : "") + ")";
    }

    private String shortReason(Throwable throwable) {
        if (throwable == null) return "알 수 없는 오류";
        return shortReason(throwable.getMessage() != null
                ? throwable.getMessage()
                : throwable.getClass().getSimpleName());
    }

    private String shortReason(String reason) {
        if (reason == null || reason.isBlank()) return "알 수 없는 오류";
        String normalized = reason.trim().replaceAll("[\\r\\n\\t]+", " ");
        return normalized.length() > 300 ? normalized.substring(0, 300) : normalized;
    }

    private String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private record SocketEnvelope(String type, OrderNotificationItemDto notification) {
    }
}
