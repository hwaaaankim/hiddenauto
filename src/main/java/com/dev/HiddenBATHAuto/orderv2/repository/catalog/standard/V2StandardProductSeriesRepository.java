package com.dev.HiddenBATHAuto.orderv2.repository.catalog.standard;

import java.util.List;
import java.util.Optional;

import com.dev.HiddenBATHAuto.orderv2.model.standard.StandardProductSeries;

public interface V2StandardProductSeriesRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<StandardProductSeries> {

	List<StandardProductSeries> findByCategory_IdOrderByNameAsc(Long categoryId);

	Optional<StandardProductSeries> findByIdAndCategory_Id(Long id, Long categoryId);
}
