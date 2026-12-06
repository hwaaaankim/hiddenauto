package com.dev.HiddenBATHAuto.service.productmaster;

import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.repository.auth.CompanyRepository;
import com.dev.HiddenBATHAuto.repository.productmaster.ProductMasterRepository;
import java.time.LocalDateTime;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Product-level order visibility. Absence of a policy preserves existing public products. */
@Service
@Transactional(readOnly = true)
public class ProductOrderCompanyService {
  private final ProductMasterRepository products;
  private final CompanyRepository companies;
  private final JdbcTemplate db;

  public ProductOrderCompanyService(ProductMasterRepository products, CompanyRepository companies,
      @Qualifier("dataSource") DataSource source) {
    this.products = products;
    this.companies = companies;
    this.db = new JdbcTemplate(source);
  }

  public record CompanyOption(Long id, String name, String businessNumber) {}
  public record Policy(Long productId, Long version, boolean restricted, List<CompanyOption> companies) {}
  public record Edit(Long version, boolean restricted, List<Long> companyIds) {}

  public List<CompanyOption> search(String keyword) {
    String term = Objects.requireNonNullElse(keyword, "").strip();
    if (term.length() > 100) throw new IllegalArgumentException("검색어는 100자 이내로 입력해 주세요.");
    if (term.isEmpty()) return List.of();
    return companies.findTop50ByCompanyNameContainingOrderByCompanyNameAsc(term).stream()
        .map(c -> new CompanyOption(c.getId(), c.getCompanyName(), c.getBusinessNumber())).toList();
  }

  public Policy policy(long productId) {
    var product = products.findById(productId).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    boolean restricted = Boolean.TRUE.equals(db.query("SELECT restricted FROM tb_pm_product_order_policy WHERE product_id=?",
        (rs, n) -> rs.getBoolean(1), productId).stream().findFirst().orElse(false));
    var selected = db.query("""
        SELECT c.id,c.name,c.business_number FROM tb_pm_product_order_company a
        JOIN tb_company c ON c.id=a.company_id WHERE a.product_id=? ORDER BY c.name,c.id
        """, (rs, n) -> new CompanyOption(rs.getLong(1), rs.getString(2), rs.getString(3)), productId);
    return new Policy(productId, product.getRowVersion(), restricted, selected);
  }

  @Transactional
  public Policy save(long productId, Edit edit, String actor) {
    if (edit == null || edit.version() == null) throw new IllegalArgumentException("최신 제품 정보를 다시 조회해 주세요.");
    var product = products.findForUpdate(productId).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    if (product.getRowVersion() != edit.version()) throw new IllegalStateException("제품 정보가 변경되었습니다. 화면을 다시 조회한 뒤 저장해 주세요.");
    var ids = new LinkedHashSet<>(edit.companyIds() == null ? List.<Long>of() : edit.companyIds());
    if (ids.size() > 500 || ids.stream().anyMatch(id -> id == null || id <= 0))
      throw new IllegalArgumentException("주문 가능한 업체는 최대 500곳까지 지정할 수 있습니다.");
    if (edit.restricted() && ids.isEmpty()) throw new IllegalArgumentException("특정 업체만 주문 가능으로 설정하려면 거래처를 한 곳 이상 추가해 주세요.");
    if (edit.restricted() && companies.findAllById(ids).size() != ids.size())
      throw new IllegalArgumentException("삭제되었거나 존재하지 않는 업체가 있습니다. 허용 업체를 다시 선택해 주세요.");
    db.update("""
        INSERT INTO tb_pm_product_order_policy(product_id,restricted,updated_by,updated_at) VALUES (?,?,?,CURRENT_TIMESTAMP)
        ON DUPLICATE KEY UPDATE restricted=VALUES(restricted),updated_by=VALUES(updated_by),updated_at=CURRENT_TIMESTAMP
        """, productId, edit.restricted(), actor);
    db.update("DELETE FROM tb_pm_product_order_company WHERE product_id=?", productId);
    if (edit.restricted()) for (Long companyId : ids)
      db.update("INSERT INTO tb_pm_product_order_company(product_id,company_id) VALUES (?,?)", productId, companyId);
    product.setUpdatedBy(actor);
    product.setUpdatedAt(LocalDateTime.now());
    products.flush();
    return policy(productId);
  }

  /** One query per catalog, before series counts, covers, prices and options are derived. */
  public Set<Long> deniedIds(Long companyId) {
    return new HashSet<>(db.queryForList("""
        SELECT p.product_id FROM tb_pm_product_order_policy p WHERE p.restricted=1
        AND NOT EXISTS (SELECT 1 FROM tb_pm_product_order_company a
                        WHERE a.product_id=p.product_id AND a.company_id=?)
        """, Long.class, companyId == null ? -1L : companyId));
  }

  public void requireAllowed(long productId, Long companyId) {
    Integer denied = db.queryForObject("""
        SELECT COUNT(*) FROM tb_pm_product_order_policy p WHERE p.product_id=? AND p.restricted=1
        AND NOT EXISTS (SELECT 1 FROM tb_pm_product_order_company a
                        WHERE a.product_id=p.product_id AND a.company_id=?)
        """, Integer.class, productId, companyId == null ? -1L : companyId);
    if (denied != null && denied > 0)
      throw new ProductStorefrontService.UnavailableConfiguration("현재 소속 업체에서 주문할 수 없는 제품입니다. 허용 업체 설정이 변경되었을 수 있습니다.");
  }

  public Long viewerCompany() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !(auth.getPrincipal() instanceof PrincipalDetails account) || account.getCompany() == null) return null;
    boolean customer = auth.getAuthorities().stream().anyMatch(a -> Set.of("ROLE_CUSTOMER_REPRESENTATIVE", "ROLE_CUSTOMER_EMPLOYEE").contains(a.getAuthority()));
    return customer ? account.getCompany().getId() : null;
  }

  private boolean staffViewer() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getAuthorities().stream().anyMatch(a ->
        Set.of("ROLE_ADMIN", "ROLE_MANAGEMENT", "ROLE_INTERNAL_EMPLOYEE").contains(a.getAuthority()));
  }

  public Set<Long> publicDeniedIds() {
    return staffViewer() ? Set.of() : deniedIds(viewerCompany());
  }

  public void requirePublicAllowed(long productId) {
    if (staffViewer()) return;
    try { requireAllowed(productId, viewerCompany()); }
    catch (ProductStorefrontService.UnavailableConfiguration denied) {
      throw new NoSuchElementException("현재 조회할 수 없는 제품입니다.");
    }
  }

  /** A copy inherits the whitelist as independent rows, including an empty restricted policy. */
  @Transactional
  public void copy(long source, long target, String actor) {
    db.update("""
        INSERT INTO tb_pm_product_order_policy(product_id,restricted,updated_by,updated_at)
        SELECT ?,restricted,?,CURRENT_TIMESTAMP FROM tb_pm_product_order_policy WHERE product_id=?
        """, target, actor, source);
    db.update("""
        INSERT INTO tb_pm_product_order_company(product_id,company_id)
        SELECT ?,company_id FROM tb_pm_product_order_company WHERE product_id=?
        """, target, source);
  }
}
