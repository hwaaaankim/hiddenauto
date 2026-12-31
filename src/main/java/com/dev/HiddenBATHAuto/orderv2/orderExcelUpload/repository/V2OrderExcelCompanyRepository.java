package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.repository;

import java.util.List;
import java.util.Optional;


import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public interface V2OrderExcelCompanyRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<Company> {
    Optional<Company> findByBusinessNumber(String businessNumber);

    List<Company> findByCompanyName(String companyName);

    @Query(value = "select c.id,c.name,c.point,c.created_at,c.updated_at,c.sales_manager_id,c.origin_address,c.jibun_address,c.zip_code,c.road_address,c.detail_address,c.do_name,c.si_name,c.gu_name,c.business_number from tb_company c where replace(coalesce(c.name, ''), ' ', '') = :normalizedName", nativeQuery = true)
    List<Company> findByCompanyNameWithoutSpaces(@Param("normalizedName") String normalizedName);
}
