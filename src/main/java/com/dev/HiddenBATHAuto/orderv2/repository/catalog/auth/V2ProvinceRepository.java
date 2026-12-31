package com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth;

import java.util.List;
import java.util.Optional;

import com.dev.HiddenBATHAuto.orderv2.model.auth.Province;

public interface V2ProvinceRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<Province> {

    Optional<Province> findByName(String name);

    List<Province> findAllByOrderByNameAsc();
}
