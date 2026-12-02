package com.dev.HiddenBATHAuto.repository.analytics;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.model.task.Order;
import com.dev.HiddenBATHAuto.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.dto.analytics.AnalyticsOrderRow;

public interface AnalyticsOrderRepository extends JpaRepository<Order, Long> {
    @Query("select min(o.createdAt) from Order o")
    LocalDateTime findEarliestAnalyticsDate();


    @Query("select d from DeliveryMethod d order by d.id")
    List<com.dev.HiddenBATHAuto.model.caculate.DeliveryMethod> deliveryOptions();

    // Scalar selection avoids inverse one-to-one lookups, formulas and unrelated entity fields.
    @Query("""
            select new com.dev.HiddenBATHAuto.dto.analytics.AnalyticsOrderRow(
                o.id,o.createdAt,o.status,o.quantity,o.totalAmount,o.supplyPrice,o.standard,
                t.id,m.id,m.name,c.id,c.companyName,c.doName,c.siName,c.guName,
                i.productName,i.optionJson,d.id,d.methodName,h.id,h.name,o.preferredDeliveryDate,
                o.siteZipCode,o.siteDoName,o.siteSiName,o.siteGuName,o.siteRoadAddress,o.siteDetailAddress,
                o.zipCode,o.doName,o.siName,o.guName,o.roadAddress,o.detailAddress)
            from Order o left join o.task t left join t.requestedBy m left join m.company c
            left join o.orderItem i left join o.deliveryMethod d left join o.assignedDeliveryHandler h
            where (:from is null or o.createdAt >= :from)
              and (:to is null or o.createdAt < :to)
              and (o.status is null or o.status <> :excludedStatus)
              and (:companyFiltered=false or (:companyId is null and c.id is null) or c.id=:companyId)
              and (:methodFiltered=false or (:methodId is null and d.id is null) or d.id=:methodId)
              and (:handlerFiltered=false or (:handlerId is null and h.id is null) or h.id=:handlerId)
            order by o.id
            """)
    List<AnalyticsOrderRow> findRowsForAnalytics(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
            @Param("excludedStatus") OrderStatus excludedStatus,
            @Param("companyFiltered") boolean companyFiltered,@Param("companyId") Long companyId,
            @Param("methodFiltered") boolean methodFiltered,@Param("methodId") Long methodId,
            @Param("handlerFiltered") boolean handlerFiltered,@Param("handlerId") Long handlerId);

    // Kept for existing callers; the analytics service uses the scalar query above.
    @EntityGraph(attributePaths = {"task", "task.requestedBy", "task.requestedBy.company", "orderItem", "deliveryMethod", "assignedDeliveryHandler"})
    @Query("""
            select o from Order o
            where (:from is null or o.createdAt >= :from)
              and (:to is null or o.createdAt < :to)
              and (o.status is null or o.status <> :excludedStatus)
            order by o.id
            """)
    List<Order> findAllForAnalytics(@Param("from") LocalDateTime from,
                                    @Param("to") LocalDateTime to,
                                    @Param("excludedStatus") OrderStatus excludedStatus);

    interface HandlerOption { Long getId(); String getName(); String getMethodName(); }

    @Query("select distinct h.id as id, h.name as name, d.methodName as methodName from Order o join o.assignedDeliveryHandler h join o.deliveryMethod d order by h.id")
    List<HandlerOption> deliveryHandlerOptions();
}
