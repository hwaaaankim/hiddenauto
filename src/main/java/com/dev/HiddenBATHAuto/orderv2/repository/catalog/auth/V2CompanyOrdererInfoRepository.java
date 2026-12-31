package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.model.auth.CompanyOrdererInfo;

public interface V2CompanyOrdererInfoRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<CompanyOrdererInfo> {

    List<CompanyOrdererInfo> findByCompany_IdOrderByCreatedAtDescIdDesc(Long companyId);

    List<CompanyOrdererInfo> findByCompany_IdOrderByIdAsc(Long companyId);
}
