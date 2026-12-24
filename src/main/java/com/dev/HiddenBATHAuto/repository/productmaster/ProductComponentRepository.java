package com.dev.HiddenBATHAuto.repository.productmaster;

import com.dev.HiddenBATHAuto.model.productmaster.ProductComponent;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductComponentRepository extends JpaRepository<ProductComponent, Long> {

  @Query("select distinct a.product.id from ProductComponent a, ProductComponent b where a.product = b.product and a.value.id = :first and b.value.valueCode in :others")
  List<Long> conflictingProducts(@Param("first") Long first, @Param("others") Collection<String> others);

  @Query("select distinct c.group.id from ProductComponent c where c.group.id in :ids")
  List<Long> findUsedGroupIds(@Param("ids") Collection<Long> ids);

  @Query(value="select group_id from tb_pm_order_question where product_id=:id order by sort_order,group_id",nativeQuery=true)
  List<Long> orderQuestionIds(@Param("id") Long id);

  @Query(value="select count(*) from tb_pm_order_question where group_id=:id",nativeQuery=true)
  long orderQuestionCount(@Param("id") Long id);

  boolean existsByGroupId(Long groupId);

  boolean existsByValueId(Long valueId);

  @Query(
      """
            select c from ProductComponent c
            join fetch c.group g
            left join fetch c.value v
            where c.product.id in :productIds
            order by c.product.id, c.sortOrder, c.id
            """)
  List<ProductComponent> findDetailedByProductIds(@Param("productIds") Collection<Long> productIds);

  @Query(
      """
            select c from ProductComponent c
            join fetch c.group g
            left join fetch c.value v
            where c.product.id = :productId
            order by c.sortOrder, c.id
            """)
  List<ProductComponent> findDetailedByProductId(@Param("productId") Long productId);
}
