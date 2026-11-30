package com.dev.HiddenBATHAuto.service.analytics;

import com.dev.HiddenBATHAuto.model.task.Order;
import com.dev.HiddenBATHAuto.service.order.DeliveryMethodAssignmentPolicy;

/** Analytics reads existing assignments; it never assigns or changes delivery staff. */
public final class AnalyticsDeliveryPolicy {
    private AnalyticsDeliveryPolicy() {}

    public static boolean handled(Order order) {
        return DeliveryMethodAssignmentPolicy.isDirectOrSite(order.getDeliveryMethod());
    }

    public static boolean delivery(Order order) {
        var method = order.getDeliveryMethod();
        return method != null && method.getId() != null
                && !DeliveryMethodAssignmentPolicy.normalize(method.getMethodName()).isEmpty()
                && !DeliveryMethodAssignmentPolicy.containsKeyword(method.getMethodName(), "미배송");
    }

    public static boolean site(Order order) {
        return handled(order) && DeliveryMethodAssignmentPolicy.containsKeyword(order.getDeliveryMethod().getMethodName(), "현장배송");
    }

    public static String handlerKey(Order order) {
        return order.getAssignedDeliveryHandler() == null || order.getAssignedDeliveryHandler().getId() == null
                ? "UNASSIGNED" : order.getAssignedDeliveryHandler().getId().toString();
    }

    public static String handlerName(Order order) {
        if ("UNASSIGNED".equals(handlerKey(order))) return "배송 담당자 미지정";
        String name = order.getAssignedDeliveryHandler().getName();
        return (name == null || name.isBlank() ? "이름 미등록" : name.trim()) + " (#" + handlerKey(order) + ")";
    }
}
