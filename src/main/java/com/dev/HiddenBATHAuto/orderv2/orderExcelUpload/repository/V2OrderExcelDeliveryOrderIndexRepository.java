package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.repository;

import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.model.task.DeliveryOrderIndex;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderExcelDeliveryOrderIndexRepository extends JpaRepository<DeliveryOrderIndex, Long> {
    @Query("select max(d.orderIndex) from DeliveryOrderIndex d where d.deliveryHandler.id = :deliveryHandlerId and d.deliveryDate = :deliveryDate")
    Optional<Integer> findMaxOrderIndexByDeliveryHandlerAndDeliveryDate(
            @Param("deliveryHandlerId") Long deliveryHandlerId,
            @Param("deliveryDate") LocalDate deliveryDate
    );
}
