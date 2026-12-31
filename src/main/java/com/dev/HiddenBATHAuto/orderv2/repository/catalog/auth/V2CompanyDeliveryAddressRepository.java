package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.model.auth.CompanyDeliveryAddress;

public interface V2CompanyDeliveryAddressRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<CompanyDeliveryAddress> {

	List<CompanyDeliveryAddress> findByCompany_IdOrderByCreatedAtDescIdDesc(Long companyId);

	List<CompanyDeliveryAddress> findByCompany_IdOrderByIdAsc(Long companyId);
}
