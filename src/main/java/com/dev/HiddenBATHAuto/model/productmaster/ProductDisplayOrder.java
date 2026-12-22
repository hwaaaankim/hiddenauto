package com.dev.HiddenBATHAuto.model.productmaster;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Subselect;

/** Read-only, one row per product, including legacy products without a series. */
@Entity
@Immutable
@Subselect("""
    select m.product_id as id, coalesce(c.sort_order,2147483647) as category_sort,
           coalesce(m.category_id,9223372036854775807) as category_id,
           coalesce(o.display_position,9223372036854775807) as display_position
    from v_pm_series_member m
    left join tb_pm_attribute_value c on c.id=m.category_id
    left join tb_pm_series_order o on o.non_standard=m.non_standard
      and o.category_id=m.category_id and o.series_id=m.series_id
    """)
public class ProductDisplayOrder {
  @Id private Long id;
  @jakarta.persistence.Column(name="category_sort") private Integer categorySort;
  @jakarta.persistence.Column(name="category_id") private Long categoryId;
  @jakarta.persistence.Column(name="display_position") private Long position;
}
