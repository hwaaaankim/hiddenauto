package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.model.auth.District;

public interface V2DistrictRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<District> {

    List<District> findByCityId(Long cityId);

    List<District> findByProvinceId(Long provinceId);

    List<District> findByProvinceIdAndCityIsNullOrderByIdAsc(Long provinceId);

    List<District> findByCityIdOrderByIdAsc(Long cityId);
}
