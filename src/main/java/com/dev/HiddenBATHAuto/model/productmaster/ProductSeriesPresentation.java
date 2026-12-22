package com.dev.HiddenBATHAuto.model.productmaster;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "tb_pm_series_presentation", uniqueConstraints = @UniqueConstraint(name = "uk_pm_series_presentation", columnNames = {"category_value_id", "series_value_id"}))
@Getter @Setter @NoArgsConstructor
public class ProductSeriesPresentation {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
  @Column(name = "category_value_id", nullable = false) private Long categoryValueId;
  @Column(name = "series_value_id", nullable = false) private Long seriesValueId;
  @Column(name = "display_price", precision = 15, scale = 0) private BigDecimal price;
  @Column(name = "price_suffix", length = 30) private String suffix;
  @Column(name = "available_sizes_json", columnDefinition="LONGTEXT") private String availableSizesJson;
  @Column(name = "updated_by", nullable = false, length = 100) private String updatedBy;
  @Column(name = "updated_at", nullable = false) private LocalDateTime updatedAt;
  @Version @Column(name = "row_version", nullable = false) private long rowVersion;
}
