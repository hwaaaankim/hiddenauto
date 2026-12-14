package com.dev.HiddenBATHAuto.repository.productmaster;

import com.dev.HiddenBATHAuto.model.productmaster.ProductSeriesPresentation;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductSeriesPresentationRepository extends JpaRepository<ProductSeriesPresentation, Long> {
  Optional<ProductSeriesPresentation> findByCategoryValueIdAndSeriesValueId(Long categoryValueId, Long seriesValueId);
}
