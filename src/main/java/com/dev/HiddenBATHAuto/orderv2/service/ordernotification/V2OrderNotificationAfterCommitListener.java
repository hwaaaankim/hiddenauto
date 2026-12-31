package com.dev.HiddenBATHAuto.orderv2.service.ordernotification;

import java.util.concurrent.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Component
@RequiredArgsConstructor
public class V2OrderNotificationAfterCommitListener {

    private final V2OrderNotificationDeliveryService deliveryService;

    private final ThreadPoolExecutor deliveryQueue = new ThreadPoolExecutor(
        1,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(500),
        r -> {Thread t=new Thread(r,"order-v2-notification");t.setDaemon(true);return t;},
        new ThreadPoolExecutor.CallerRunsPolicy());

    @jakarta.annotation.PreDestroy
    public void shutdown(){
        deliveryQueue.shutdown();
        try { if(!deliveryQueue.awaitTermination(10,TimeUnit.SECONDS)) deliveryQueue.shutdownNow(); }
        catch(InterruptedException e){deliveryQueue.shutdownNow();Thread.currentThread().interrupt();}
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(V2OrderNotificationsCreatedEvent event) {
        deliveryQueue.execute(()->deliver(event));
    }

    private void deliver(V2OrderNotificationsCreatedEvent event){
        for (Long notificationId : event.notificationIds()) {
            try {
                deliveryService.deliver(notificationId);
            } catch (Exception e) {
                String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                reason = reason.replaceAll("[\\r\\n\\t]+", " ");
                if (reason.length() > 300) reason = reason.substring(0, 300);
                log.warn("커밋 후 오더 알림 전달 실패 - 알림ID={}, 사유={}", notificationId, reason);
            }
        }
    }
}
