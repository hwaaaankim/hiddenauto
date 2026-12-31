package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.dev.HiddenBATHAuto.orderv2.model.task.OrderImage;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderExcelOrderImageRepository extends JpaRepository<OrderImage, Long> {
}
