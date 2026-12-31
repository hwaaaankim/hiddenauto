package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.repository;

import java.util.List;


import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.model.caculate.DeliveryMethod;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderExcelDeliveryMethodRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<DeliveryMethod> {
    List<DeliveryMethod> findAllByOrderByMethodNameAsc();

    List<DeliveryMethod> findByMethodName(String methodName);

    @Query(value = "select * from tb_delivery_method d where replace(coalesce(d.method_name, ''), ' ', '') = :normalizedMethodName order by d.id asc", nativeQuery = true)
    List<DeliveryMethod> findByMethodNameWithoutSpaces(@Param("normalizedMethodName") String normalizedMethodName);
}
