package com.dev.HiddenBATHAuto.repository.productmaster;

import com.dev.HiddenBATHAuto.model.productmaster.ProductMaster;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductMasterRepository
    extends JpaRepository<ProductMaster, Long>, JpaSpecificationExecutor<ProductMaster> {
  /** Catalog rows exclude large process/pricing JSON, stock history and lazy collections. */
  interface CatalogRow {
    Long getId(); String getProductName(); String getProductCode(); String getCatalogCode();
    String getQrPublicToken(); boolean isNonStandard();
    com.dev.HiddenBATHAuto.enums.productmaster.ProductMasterStatus getStatus();
    int getCurrentStock(); String getStudioDefinitionJson();
    java.math.BigDecimal getProductionHours(); java.math.BigDecimal getUnitPrice();
  }

  @Query("""
      select p.id as id,p.productName as productName,p.productCode as productCode,
        p.catalogCode as catalogCode,p.qrPublicToken as qrPublicToken,p.nonStandard as nonStandard,
        p.status as status,p.currentStock as currentStock,p.studioDefinitionJson as studioDefinitionJson,
        p.productionHours as productionHours,p.unitPrice as unitPrice
      from ProductMaster p where p.nonStandard=:nonStandard and p.status<>:discontinued
        and (:activeOnly=false or p.status=:active) and p.id not in :excluded
        and p.studioDefinitionJson is not null order by p.id
      """)
  java.util.List<CatalogRow> findCatalogRows(@Param("nonStandard") boolean nonStandard,
      @Param("activeOnly") boolean activeOnly,@Param("excluded") java.util.Collection<Long> excluded,
      @Param("active") com.dev.HiddenBATHAuto.enums.productmaster.ProductMasterStatus active,
      @Param("discontinued") com.dev.HiddenBATHAuto.enums.productmaster.ProductMasterStatus discontinued);

  java.util.Optional<ProductMaster> findByCatalogCode(String code);

  long countByNonStandard(boolean nonStandard);

  long countByNonStandardAndStatus(
      boolean nonStandard, com.dev.HiddenBATHAuto.enums.productmaster.ProductMasterStatus status);

  java.util.List<ProductMaster> findByStudioIdentityIn(java.util.Collection<String> identities);

  Optional<ProductMaster> findByStudioIdentity(String identity);

  boolean existsByStudioIdentityAndIdNot(String identity, Long id);

  boolean existsByProductNameIgnoreCase(String productName);

  boolean existsByProductNameIgnoreCaseAndIdNot(String productName, Long id);

  boolean existsByProductCode(String productCode);

  boolean existsByProductCodeAndIdNot(String productCode, Long id);

  boolean existsByCatalogCode(String catalogCode);

  boolean existsByConfigurationHash(String configurationHash);

  boolean existsByConfigurationHashAndIdNot(String configurationHash, Long id);

  Optional<ProductMaster> findByCatalogCodeIgnoreCase(String catalogCode);

  Optional<ProductMaster> findByProductCode(String productCode);

  Optional<ProductMaster> findByQrPublicToken(String qrPublicToken);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from ProductMaster p where p.id = :id")
  Optional<ProductMaster> findForUpdate(@Param("id") Long id);
}
