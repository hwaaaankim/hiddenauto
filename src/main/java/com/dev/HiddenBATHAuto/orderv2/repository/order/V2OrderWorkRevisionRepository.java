package com.dev.HiddenBATHAuto.orderv2.repository.order;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderWorkArea;
import com.dev.HiddenBATHAuto.orderv2.model.task.audit.OrderWorkRevision;

import jakarta.persistence.LockModeType;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderWorkRevisionRepository extends JpaRepository<OrderWorkRevision, Long> {

    Optional<OrderWorkRevision> findByOrder_IdAndWorkArea(Long orderId, OrderWorkArea workArea);

    List<OrderWorkRevision> findByOrder_IdInAndWorkArea(Collection<Long> orderIds, OrderWorkArea workArea);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select revision
            from OrderWorkRevision revision
            where revision.order.id = :orderId
              and revision.workArea = :workArea
            """)
    Optional<OrderWorkRevision> findForUpdate(
            @Param("orderId") Long orderId,
            @Param("workArea") OrderWorkArea workArea
    );
}
