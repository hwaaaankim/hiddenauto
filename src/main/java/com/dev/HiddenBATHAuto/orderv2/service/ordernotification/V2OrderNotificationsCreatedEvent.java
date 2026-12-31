package com.dev.HiddenBATHAuto.orderv2.service.ordernotification;

import java.util.List;

public record V2OrderNotificationsCreatedEvent(List<Long> notificationIds) {
    public V2OrderNotificationsCreatedEvent {
        notificationIds = notificationIds == null ? List.of() : List.copyOf(notificationIds);
    }
}
