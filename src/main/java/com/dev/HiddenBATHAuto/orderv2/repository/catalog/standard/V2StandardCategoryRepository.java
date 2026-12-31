package com.dev.HiddenBATHAuto.orderv2.repository.catalog.standard;

import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.model.standard.StandardCategory;

public interface V2StandardCategoryRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<StandardCategory> {

	List<StandardCategory> findAllByOrderByNameAsc();
}
