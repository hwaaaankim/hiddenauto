package com.dev.HiddenBATHAuto.orderv2.repository.notification;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationAction;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationRecipientGroup;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderChangeSourceArea;
import com.dev.HiddenBATHAuto.orderv2.model.notification.OrderNotificationPolicy;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderNotificationPolicyRepository extends JpaRepository<OrderNotificationPolicy, Long> {

    Optional<OrderNotificationPolicy> findBySourceAreaAndActionAndRecipientGroup(
            OrderChangeSourceArea sourceArea,
            OrderNotificationAction action,
            OrderNotificationRecipientGroup recipientGroup
    );

    List<OrderNotificationPolicy> findBySourceAreaAndAction(
            OrderChangeSourceArea sourceArea,
            OrderNotificationAction action
    );
}
