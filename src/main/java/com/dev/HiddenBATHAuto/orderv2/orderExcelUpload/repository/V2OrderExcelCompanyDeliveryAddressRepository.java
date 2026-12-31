package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.repository;

import java.util.List;



import com.dev.HiddenBATHAuto.orderv2.model.auth.CompanyDeliveryAddress;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderExcelCompanyDeliveryAddressRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<CompanyDeliveryAddress> {
    List<CompanyDeliveryAddress> findByCompany_IdOrderByIdAsc(Long companyId);
}
