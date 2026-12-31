package com.dev.HiddenBATHAuto.orderv2.service.nonstandard;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import com.dev.HiddenBATHAuto.orderv2.dto.nonStandardList.NonStandardOrderDeleteResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.orderchange.OrderFieldChangeCommand;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationAudience;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderChangeSourceArea;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderWorkArea;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderImage;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2DeliveryOrderIndexRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2TaskRepository;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderChangeAuditService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
@Transactional("v2Tx")
@Slf4j
public class V2NonStandardTaskBulkDeleteService {
    private final com.dev.HiddenBATHAuto.orderv2.V2Billing billing;

    private final V2OrderRepository orderRepository;
    private final V2TaskRepository taskRepository;
    private final V2DeliveryOrderIndexRepository deliveryOrderIndexRepository;
    private final V2OrderChangeAuditService orderChangeAuditService;

    /**
     * 선택된 Order 들이 속한 Task 전체 삭제
     * - Task 삭제
     * - Task 하위 Order 전체 삭제
     * - OrderItem, OrderImage, OrderHistory, TaskHistory cascade 삭제
     * - DeliveryOrderIndex 별도 삭제
     * - 이미지 파일시스템 삭제(afterCommit)
     */
    public NonStandardOrderDeleteResponse deleteTasksByOrderIds(List<Long> rawOrderIds, Member actor) {
        List<Long> orderIds = normalizeOrderIds(rawOrderIds);
        validateOrderIds(orderIds);

        List<Order> selectedOrders = orderRepository.findAllForBulkDeleteByIds(orderIds);
        if (selectedOrders.isEmpty()) {
            throw new IllegalArgumentException("삭제할 주문을 찾을 수 없습니다.");
        }

        List<Long> taskIds = selectedOrders.stream()
                .map(Order::getTask)
                .filter(Objects::nonNull)
                .map(Task::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        if (taskIds.isEmpty()) {
            throw new IllegalArgumentException("선택한 주문에 연결된 태스크가 없습니다.");
        }

        List<Order> allOrdersInTasks = orderRepository.findAllForBulkDeleteByTaskIds(taskIds);
        List<Long> allOrderIdsInTasks = allOrdersInTasks.stream()
                .map(Order::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        if(selectedOrders.size()!=orderIds.size())throw new IllegalArgumentException("선택 내역을 새로고침해 주세요.");
        return cancelOrders(allOrdersInTasks,actor);
    }

    public NonStandardOrderDeleteResponse deleteOrdersByOrderIds(List<Long> rawOrderIds, Member actor) {
        List<Long> orderIds = normalizeOrderIds(rawOrderIds);
        validateOrderIds(orderIds);

        List<Order> orders = orderRepository.findAllForBulkDeleteByIds(orderIds);
        if (orders.isEmpty()) {
            throw new IllegalArgumentException("삭제할 주문을 찾을 수 없습니다.");
        }

        if(orders.size()!=orderIds.size())throw new IllegalArgumentException("선택 내역을 새로고침해 주세요.");
        return cancelOrders(orders,actor);
    }
    private final com.dev.HiddenBATHAuto.orderv2.V2CustomerChange changes;
    private NonStandardOrderDeleteResponse cancelOrders(List<Order> rows,Member actor){
        if(actor==null || actor.getId()==null)throw new IllegalArgumentException("관리자 로그인이 필요합니다.");
        var active=rows.stream().filter(x->x.getStatus()!=com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus.CANCELED).sorted(java.util.Comparator.comparing(Order::getId)).toList();
        if(active.isEmpty())throw new IllegalArgumentException("이미 취소된 발주입니다.");
        billing.preflight(active.stream().map(Order::getId).toList());
        for(var o:active){
            var b=billing.locked(o.getId());
            if(b==null||b.approved()||b.paid()>0)throw new IllegalArgumentException("입금 또는 승인 건은 정산 화면에서 처리해 주세요.");
            changes.reviewBy(b.company(),o.getId(),actor.getId(),actor.getUsername(),actor.getName(),"adminCancel");
        }
        return NonStandardOrderDeleteResponse.builder().success(true).message("미확정 발주 "+active.size()+"건을 취소했습니다. 거래 이력과 첨부파일은 보존됩니다.")
            .requestedOrderCount(rows.size()).deletedOrderCount(active.size()).deletedTaskCount(0).build();
    }
    private void validateOrderIds(List<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            throw new IllegalArgumentException("삭제할 주문을 하나 이상 선택해 주세요.");
        }
    }

    private List<Long> normalizeOrderIds(Collection<Long> rawOrderIds) {
        if (rawOrderIds == null) {
            return List.of();
        }
        return new ArrayList<>(new LinkedHashSet<>(
                rawOrderIds.stream()
                        .filter(Objects::nonNull)
                        .toList()
        ));
    }

}
