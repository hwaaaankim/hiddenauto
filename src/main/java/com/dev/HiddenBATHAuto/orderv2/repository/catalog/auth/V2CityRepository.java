package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.model.auth.City;

public interface V2CityRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<City> {

	List<City> findByProvinceId(Long provinceId);

	List<City> findByProvinceIdOrderByIdAsc(Long provinceId);
}
