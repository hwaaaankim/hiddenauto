package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;
import java.util.Optional;

import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;

public interface V2CompanyRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<Company> {

	Company findByCompanyName(String name);

    Optional<Company> findByBusinessNumber(String businessNumber);

    List<Company> findTop50ByCompanyNameContainingOrderByCompanyNameAsc(String keyword);
}
