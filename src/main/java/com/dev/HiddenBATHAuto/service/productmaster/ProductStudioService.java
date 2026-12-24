package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioCustomerDtos.PriceQuote;
import com.dev.HiddenBATHAuto.enums.productmaster.*;
import com.dev.HiddenBATHAuto.model.productmaster.*;
import com.dev.HiddenBATHAuto.repository.productmaster.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductStudioService {
  public static final int MAX_GENERATE = 10_000;
  private final ProductActualRepository actuals;
  private final ProductFaqTopicRepository faqTopics;
  private final ProductMasterRepository products;
  private final ProductComponentRepository components;
  private final SeriesOrderService seriesOrder;
  private final ProductAttributeValueRepository values;
  private final ProductStudioAttributeService attributes;
  private final ProductStudioAssetService assets;
  private final ProductMasterCodeService codes;
  private final ProductInventoryService inventory;
  private final ProductStudioDeletionService deletions;
  private final SubcategoryMembers categoryMembers;
  private final ProductOrderCompanyService orderCompanies;
  private final ProductStudioJson json;
  private final ProductSeriesPresentationService seriesPresentations;
  // Deferred to avoid the pricing -> studio -> pricing constructor dependency cycle.
  private final ObjectProvider<ProductPricingService> pricing;
  private final EntityManager entityManager;

  private record Plan(
      List<ProductAttributeGroup> groups,
      List<List<Variant>> axes,
      List<NameToken> tokens,
      long count,
      String stamp,
      boolean custom) {}

  private Plan plan(GenerateRequest request) {
    if (request == null
        || list(request.groups()).size() < 3
        || request.groups().size() > MAX_QUESTIONS)
      throw new IllegalArgumentException("대분류·중분류·시리즈를 포함하여 3~100개 그룹을 선택해 주세요.");
    List<ProductAttributeGroup> groups = new ArrayList<>();
    Set<Long> ids = new HashSet<>();
    Set<String> roles = new HashSet<>();
    for (GroupSelection selected : request.groups()) {
      if (selected == null || selected.groupId() == null || !ids.add(selected.groupId()))
        throw new IllegalArgumentException("그룹이 중복되었거나 올바르지 않습니다.");
      ProductAttributeGroup g = attributes.require(selected.groupId());
      if (!g.isActive())
        throw new IllegalArgumentException(g.getManagementLabel() + " 그룹이 비활성화되어 있습니다.");
      groups.add(g);
      if (ProductStudioAttributeService.BASE.contains(g.getSystemRole().name())
          && !roles.add(g.getSystemRole().name()))
        throw new IllegalArgumentException("각 기본그룹은 한 번씩만 선택해 주세요.");
    }
    if (!roles.containsAll(ProductStudioAttributeService.BASE))
      throw new IllegalArgumentException("대분류·중분류·시리즈는 필수입니다.");
    boolean custom = request.nonStandard();
    if (!custom && groups.stream().anyMatch(ProductAttributeGroup::isNonStandard))
      throw new IllegalArgumentException("규격 제품에는 비규격 그룹을 추가할 수 없습니다.");
    if (custom
        && groups.stream()
            .anyMatch(
                g ->
                    !ProductStudioAttributeService.BASE.contains(g.getSystemRole().name())
                        && !g.isNonStandard()))
      throw new IllegalArgumentException(
          "비규격 제품은 세 기본그룹을 제외한 모든 그룹이 비규격이어야 합니다. 규격 그룹을 제거하거나 비규격 그룹으로 교체해 주세요.");
    List<List<Variant>> axes = new ArrayList<>();
    long count = 1;
    for (int i = 0; i < groups.size(); i++) {
      ProductAttributeGroup g = groups.get(i);
      GroupSelection s = request.groups().get(i);
      List<Variant> axis = new ArrayList<>();
      if (g.isNonStandard()) {
        if (!list(s.valueIds()).isEmpty() || !map(s.inputs()).isEmpty())
          throw new IllegalArgumentException("비규격 그룹의 보기·입력 필드는 비규격 관리에서 설정합니다.");
        axis.add(new Variant(g.getId(), List.of(), Map.of()));
      } else if (choice(attributes.control(g))) {
        List<Long> selected =
            s.valueIds() == null
                ? g.getValues().stream()
                    .filter(ProductAttributeValue::isActive)
                    .map(ProductAttributeValue::getId)
                    .toList()
                : s.valueIds();
        if (selected.isEmpty()
            || selected.size() > 200
            || new HashSet<>(selected).size() != selected.size())
          throw new IllegalArgumentException(
              g.getManagementLabel() + ": 보기를 하나 이상 활성화해 주세요. 중복은 허용하지 않습니다.");
        Map<Long, ProductAttributeValue> available =
            g.getValues().stream().collect(Collectors.toMap(ProductAttributeValue::getId, v -> v));
        for (Long id : selected) {
          ProductAttributeValue v = available.get(id);
          if (v == null || !v.isActive())
            throw new IllegalArgumentException("다른 그룹 또는 비활성화된 보기가 포함되어 있습니다.");
          if (!map(s.inputs()).isEmpty())
            throw new IllegalArgumentException("선택형에는 입력값을 섞을 수 없습니다.");
          Map<String, Object> input = Map.of();
          if (g.getSystemRole() != ProductAttributeRole.SUBCATEGORY) axis.add(new Variant(g.getId(), List.of(id), input));
        }
        if (g.getSystemRole() == ProductAttributeRole.SUBCATEGORY) axis.add(new Variant(g.getId(), List.copyOf(selected), Map.of()));
      } else {
        if (!list(s.valueIds()).isEmpty())
          throw new IllegalArgumentException("입력형 그룹은 선택 보기를 사용할 수 없습니다.");
        if (!map(s.inputs()).isEmpty())
          throw new IllegalArgumentException("주문 추가정보에는 고정값을 등록할 수 없습니다. 화면을 새로고침해 주세요.");
        // Retain the group in the generation stamp and locks, but never generate a SKU axis.
        continue;
      }
      if (count > MAX_GENERATE / axis.size())
        throw new IllegalArgumentException("한 번에 최대 10,000개까지 생성할 수 있습니다. 활성 옵션을 나누어 생성해 주세요.");
      count *= axis.size();
      axes.add(axis);
    }
    List<NameToken> tokens = validateTokens(request.nameTokens(), groups.stream().filter(g -> !extra(g)).toList());
    String stamp =
        codes.configurationHash(
            json.write(
                    groups.stream()
                        .map(
                            g ->
                                List.of(
                                    g.getId(),
                                    g.getRowVersion(),
                                    g.getValues().stream()
                                        .map(v -> List.of(v.getId(), v.getRowVersion()))
                                        .toList()))
                        .toList())
                + json.write(request.groups())
                + json.write(tokens)
                + custom);
    return new Plan(groups, axes, tokens, count, stamp, custom);
  }

  private boolean extra(ProductAttributeGroup g) {
    return !g.isNonStandard() && !choice(attributes.control(g));
  }

  private List<GroupView> orderQuestions(ProductMaster product) {
    var ids = components.orderQuestionIds(product.getId());
    if (ids.isEmpty()) return List.of();
    var groups = attributes.customerCatalog(ids).stream().collect(Collectors.toMap(GroupView::id,g -> g));
    return ids.stream().map(id -> {
      GroupView g = groups.get(id);
      if (g == null || g.nonStandard() || choice(g.control()))
        throw new IllegalStateException("주문 추가정보 그룹 구성을 확인해 주세요.");
      return g;
    }).toList();
  }

  private void saveQuestions(ProductMaster product, List<Long> ids, boolean creating) {
    if (!creating) {
      if (ids.equals(components.orderQuestionIds(product.getId()))) return;
      entityManager.createNativeQuery("delete from tb_pm_order_question where product_id=?1")
          .setParameter(1,product.getId()).executeUpdate();
    }
    int index=0;
    for (Long id : ids) {
      entityManager.createNativeQuery("insert into tb_pm_order_question(product_id,group_id,sort_order) values(?1,?2,?3)")
          .setParameter(1,product.getId()).setParameter(2,id).setParameter(3,index++).executeUpdate();
    }
  }

  /** Customer answers are line data. They never feed product identity, pricing or inventory. */
  public Map<String,Answer> orderAnswers(ProductView p, Map<String,Answer> submitted, String actor) {
    if (p.nonStandard()) throw new IllegalArgumentException("규격제품만 처리할 수 있습니다.");
    Map<String,Answer> clean = new TreeMap<>();
    Set<String> allowed = new HashSet<>();
    List<Question> uploads = new ArrayList<>();
    for (GroupView g : list(p.orderQuestions())) {
      if (!g.active() || !g.askQuestion()) continue;
      allowed.add(g.key());
      Answer a = submitted.getOrDefault(g.key(),empty());
      if (a==null || !list(a.choices()).isEmpty() || a.diagram()!=null ||
          !g.fields().stream().map(Field::key).collect(Collectors.toSet()).containsAll(map(a.fields()).keySet()))
        throw new IllegalArgumentException(g.labels().customer()+" 입력 항목을 확인해 주세요.");
      Map<String,Object> fields = new TreeMap<>();
      for (Field f : g.fields()) {
        Object raw=map(a.fields()).get(f.key());
        String label=f.labels().customer();
        if (raw instanceof String str) raw=str.replace("\r\n","\n").replace('\r','\n').strip();
        if (raw==null || raw instanceof String str && str.isBlank() ||
            g.control()==Control.FILE && raw instanceof List<?> files && files.isEmpty()) {
          if (f.required() || g.control()==Control.FILE && f.minFiles()!=null && f.minFiles()>0)
            throw new IllegalArgumentException(label+" 항목을 입력해 주세요.");
          continue;
        }
        if (raw instanceof String text && text.codePoints().anyMatch(c -> Character.isISOControl(c) && c!=10 && c!=9))
          throw new IllegalArgumentException(label+" 입력 문자를 확인해 주세요.");
        String issue=valueError(g.control(),f,raw);
        if (issue!=null) throw new IllegalArgumentException(label+" · "+issue);
        if (raw instanceof List<?> ids && (new HashSet<>(ids).size()!=ids.size() ||
            ids.stream().anyMatch(x -> !(x instanceof String))))
          throw new IllegalArgumentException(label+" 첨부파일을 확인해 주세요.");
        fields.put(f.key(),g.control()==Control.NUMBER ? number(raw).stripTrailingZeros().toPlainString() : raw);
      }
      if (!fields.isEmpty()) clean.put(g.key(),new Answer(List.of(),fields,null));
      if (g.control()==Control.FILE)
        uploads.add(new Question(g.key(),g.id(),g.labels(),g.control(),false,true,false,false,
            g.question(),g.guide(),List.of(),g.fields(),List.of(),List.of(),null,g.helpDisplay()));
    }
    if (!allowed.containsAll(submitted.keySet()))
      throw new IllegalArgumentException("제품의 추가 질문이 변경되었습니다. 제품을 다시 확인해 주세요.");
    if (!uploads.isEmpty()) assets.validateAnswers(new Process(2,uploads,List.of()),clean,actor);
    return clean;
  }

  private Map<String, Object> normalizeInputs(ProductAttributeGroup g, Map<String, Object> raw) {
    List<Field> fields = attributes.fieldsFor(g);
    fields(attributes.control(g), fields, false);
    Map<String, Object> result = new LinkedHashMap<>();
    Map<String, Object> input = map(raw);
    Set<String> keys = fields.stream().map(Field::key).collect(Collectors.toSet());
    if (!keys.containsAll(input.keySet()))
      throw new IllegalArgumentException("알 수 없는 입력 필드가 있습니다.");
    for (Field f : fields) {
      Object v = input.getOrDefault(f.key(), f.useDefault() ? f.placeholder() : null);
      boolean missing =
          v == null
              || v instanceof String s && s.isBlank()
              || v instanceof List<?> l && l.isEmpty();
      if (missing) {
        if (f.required())
          throw new IllegalArgumentException(f.labels().management() + " 값을 입력해 주세요.");
        continue;
      }
      String error = valueError(attributes.control(g), f, v);
      if (error != null) throw new IllegalArgumentException(f.labels().management() + ": " + error);
      result.put(
          f.key(), attributes.control(g) == Control.NUMBER ? number(v).stripTrailingZeros() : v);
    }
    return result;
  }

  private List<NameToken> validateTokens(
      List<NameToken> supplied, List<ProductAttributeGroup> groups) {
    List<NameToken> tokens =
        supplied == null
            ? groups.stream()
                .filter(ProductAttributeGroup::isIncludeInName)
                .map(g -> new NameToken(g.getId(), "-", "", ""))
                .toList()
            : supplied;
    Set<Long>
        allowed =
            groups.stream()
                .filter(ProductAttributeGroup::isIncludeInName)
                .map(ProductAttributeGroup::getId)
                .collect(Collectors.toSet()),
        seen = new HashSet<>();
    if (tokens.size() > MAX_QUESTIONS) throw new IllegalArgumentException("제품명 요소가 너무 많습니다.");
    for (NameToken t : tokens)
      if (t == null
          || !allowed.contains(t.groupId())
          || !seen.add(t.groupId())
          || text(t.before()).length() > 30
          || text(t.prefix()).length() > 30
          || text(t.suffix()).length() > 30)
        throw new IllegalArgumentException("제품명 구성요소 또는 구분문자를 확인해 주세요.");
    return List.copyOf(tokens);
  }

  private List<Variant> variant(Plan plan, long index) {
    if (index < 0 || index >= plan.count())
      throw new IllegalArgumentException("미리보기 항목 번호가 잘못되었습니다.");
    List<Variant> result = new ArrayList<>(Collections.nCopies(plan.axes().size(), null));
    for (int i = plan.axes().size() - 1; i >= 0; i--) {
      List<Variant> axis = plan.axes().get(i);
      result.set(i, axis.get((int) (index % axis.size())));
      index /= axis.size();
    }
    return result;
  }

  private String identity(List<Variant> selected, boolean custom) {
    String original = identity(selected);
    return custom
            && selected.stream().noneMatch(v -> attributes.require(v.groupId()).isNonStandard())
        ? codes.configurationHash("CUSTOM|" + original)
        : original;
  }

  public String identity(List<Variant> selected) {
    List<Object> parts = new ArrayList<>();
    for (Variant v : selected) {
      ProductAttributeGroup g = attributes.require(v.groupId());
      if (extra(g)) continue;
      List<String> optionCodes =
          list(v.valueIds()).stream()
              .map(
                  id ->
                      g.getValues().stream()
                          .filter(x -> id.equals(x.getId()))
                          .findFirst()
                          .orElseThrow(() -> new IllegalArgumentException("그룹과 보기가 일치하지 않습니다."))
                          .getValueCode())
              .sorted()
              .toList();
      parts.add(
          List.of(
              g.getGroupCode(),
              g.isNonStandard() ? "CUSTOM" : "FIXED",
              optionCodes,
              canonical(map(v.inputs()))));
    }
    parts.sort(Comparator.comparing(o -> ((List<?>) o).get(0).toString()));
    return codes.configurationHash(json.write(parts));
  }

  private Object canonical(Object value) {
    if (value instanceof Map<?, ?> m) {
      Map<String, Object> sorted = new TreeMap<>();
      m.forEach((k, v) -> sorted.put(String.valueOf(k), canonical(v)));
      return sorted;
    }
    if (value instanceof Number n)
      return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
    if (value instanceof List<?> l)
      return l.stream().map(this::canonical).sorted(Comparator.comparing(json::write)).toList();
    return value;
  }

  private String generatedName(List<Variant> selected, List<NameToken> tokens) {
    Map<Long, Variant> byId = selected.stream().collect(Collectors.toMap(Variant::groupId, v -> v));
    StringBuilder name = new StringBuilder();
    for (NameToken token : tokens) {
      Variant v = byId.get(token.groupId());
      if (v == null) continue;
      ProductAttributeGroup g = attributes.require(v.groupId());
      String part;
      if (g.isNonStandard()) continue;
      if (choice(attributes.control(g)))
        part =
            list(v.valueIds()).stream()
                .map(
                    id ->
                        g.getValues().stream()
                            .filter(x -> id.equals(x.getId()))
                            .findFirst()
                            .orElseThrow())
                .map(attributes::namePart)
                .filter(s -> !s.isBlank())
                .collect(Collectors.joining("+"));
      else
        part =
            attributes.fieldsFor(g).stream()
                .filter(f -> map(v.inputs()).containsKey(f.key()))
                .map(f -> text(f.namePart()) + display(map(v.inputs()).get(f.key())))
                .collect(Collectors.joining("*"));
      if (part.isBlank()) continue;
      if (name.length() > 0) name.append(text(token.before()));
      name.append(text(token.prefix())).append(part).append(text(token.suffix()));
    }
    return name.toString();
  }

  private String display(Object value) {
    return value instanceof BigDecimal n
        ? n.stripTrailingZeros().toPlainString()
        : String.valueOf(value);
  }

  public Preview preview(GenerateRequest request) {
    Plan plan = plan(request);
    int offset = Math.max(0, request.offset()),
        limit = request.limit() <= 0 ? 100 : Math.min(200, request.limit());
    if (offset >= plan.count()) throw new IllegalArgumentException("미리보기 페이지 범위를 확인해 주세요.");
    List<PreviewRow> rows = new ArrayList<>();
    for (long i = offset; i < Math.min(plan.count(), (long) offset + limit); i++) {
      List<Variant> v = variant(plan, i);
      String hash = identity(v, plan.custom()), name = generatedName(v, plan.tokens());
      rows.add(
          new PreviewRow(
              i + ":" + hash,
              name,
              v,
              null,
              null,
              name.isBlank() || name.length() > 160
                  ? List.of("제품명을 1~160자로 입력해 주세요.")
                  : List.of()));
    }
    // Custom products may share every classification and group. Their process is product-local.
    Map<String, ProductMaster> existing =
        plan.custom() ? Map.of()
            : duplicates(rows.stream().map(r -> r.key().substring(r.key().indexOf(':') + 1)).toList());
    rows =
        rows.stream()
            .map(
                r -> {
                  ProductMaster duplicate =
                      existing.get(r.key().substring(r.key().indexOf(':') + 1));
                  return new PreviewRow(
                      r.key(),
                      r.productName(),
                      r.variants(),
                      duplicate == null ? null : duplicate.getId(),
                      duplicate == null ? null : duplicate.getProductName(),
                      r.errors());
                })
            .toList();
    return new Preview(plan.count(), offset, limit, rows, plan.stamp());
  }

  private Map<String, ProductMaster> duplicates(Collection<String> identities) {
    Map<String, ProductMaster> result = new HashMap<>();
    List<String> keys = new ArrayList<>(identities);
    for (int start = 0; start < keys.size(); start += 500)
      for (ProductMaster p :
          products.findByStudioIdentityIn(keys.subList(start, Math.min(keys.size(), start + 500))))
        result.put(p.getStudioIdentity(), p);
    return result;
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public List<Long> register(RegisterRequest request, String actor) {
    if (request == null || list(request.rows()).isEmpty() || request.rows().size() > MAX_GENERATE)
      throw new IllegalArgumentException("등록할 미리보기 항목을 선택해 주세요.");
    Plan plan = plan(request.generation());
    plan.groups().stream()
        .sorted(Comparator.comparing(ProductAttributeGroup::getId))
        .forEach(g -> entityManager.lock(g, LockModeType.PESSIMISTIC_WRITE));
    // Re-read locked definitions before accepting the preview version.
    for (ProductAttributeGroup g : plan.groups()) entityManager.refresh(g);
    plan = plan(request.generation());
    if (!Objects.equals(plan.stamp(), request.definitionStamp()))
      throw new IllegalStateException("그룹·옵션 또는 생성 조건이 변경되었습니다. 미리보기를 다시 생성해 주세요.");
    List<List<Variant>> selections = new ArrayList<>();
    List<String> names = new ArrayList<>();
    Set<String> hashes = new HashSet<>(), fileIds = new HashSet<>();
    for (RegistrationRow row : request.rows()) {
      if (row == null || row.key() == null) throw new IllegalArgumentException("미리보기 행 정보가 없습니다.");
      long index;
      try {
        index = Long.parseLong(row.key().split(":", 2)[0]);
      } catch (RuntimeException e) {
        throw new IllegalArgumentException("미리보기 행 정보가 잘못되었습니다.");
      }
      List<Variant> v = variant(plan, index);
      String hash = identity(v, plan.custom());
      if (!row.key().equals(index + ":" + hash) || !hashes.add(hash))
        throw new IllegalArgumentException("미리보기 사양이 변경되었거나 같은 제품이 중복 선택되었습니다.");
      String name =
          row.productName() == null ? generatedName(v, plan.tokens()) : row.productName().trim();
      validateName(name);
      if (row.initialStock() < 0 || row.initialStock() > 10_000_000)
        throw new IllegalArgumentException("최초재고는 0~10,000,000입니다.");
      assets.validateStaged(row.assetIds(), actor, "PRODUCT", null);
      for (String id : list(row.assetIds()))
        if (!fileIds.add(id))
          throw new IllegalArgumentException("같은 임시 파일을 여러 제품에 공유할 수 없습니다. 각 제품에 파일을 다시 추가해 주세요.");
      selections.add(v);
      names.add(name);
    }
    Map<String, ProductMaster> existing = plan.custom() ? Map.of() : duplicates(hashes);
    if (!existing.isEmpty())
      throw new IllegalStateException(
          "동일 제품이 이미 등록되어 있습니다: "
              + existing.values().stream()
                  .map(p -> p.getProductName() + " (#" + p.getId() + ")")
                  .limit(10)
                  .collect(Collectors.joining(", "))
              + ". 미리보기를 다시 열어 중복 행을 삭제해 주세요.");
    // Validate and lock presentation edits before moving any staged product files.
    if (!list(request.seriesPresentations()).isEmpty()) {
      if (plan.custom()) throw new IllegalArgumentException("비규격 제품에는 대표가격을 설정할 수 없습니다.");
      Long categoryGroup = plan.groups().stream().filter(g -> g.getSystemRole() == ProductAttributeRole.CATEGORY).findFirst().orElseThrow().getId();
      Long seriesGroup = plan.groups().stream().filter(g -> g.getSystemRole() == ProductAttributeRole.SERIES).findFirst().orElseThrow().getId();
      Set<String> registeredPairs = new HashSet<>();
      for (var selection : selections) {
        var category = selection.stream().filter(v -> v.groupId().equals(categoryGroup)).findFirst().orElseThrow();
        var series = selection.stream().filter(v -> v.groupId().equals(seriesGroup)).findFirst().orElseThrow();
        category.valueIds().forEach(c -> series.valueIds().forEach(s -> registeredPairs.add(c+":"+s)));
      }
      for (var edit : request.seriesPresentations()) if (edit == null || !registeredPairs.contains(edit.categoryValueId()+":"+edit.seriesValueId()))
        throw new IllegalArgumentException("이번에 등록할 대분류·시리즈에만 대표가격을 적용할 수 있습니다.");
      seriesPresentations.save(request.seriesPresentations(),actor);
    }
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < request.rows().size(); i++) {
      RegistrationRow row = request.rows().get(i);
      List<Variant> v = selections.get(i);
      String hash = plan.custom() ? codes.newNonStandardIdentity() : identity(v, false);
      ProductMaster p = new ProductMaster();
      validateMetadata(row.productionHours(), row.unitPrice(), row.faqTopicId(), plan.custom());
      if (plan.custom() && row.initialStock() != 0)
        throw new IllegalArgumentException("비규격 재고는 실제품 사양을 등록한 뒤 입력합니다.");
      p.setProductionHours(row.productionHours());
      p.setUnitPrice(plan.custom() ? null : row.unitPrice());
      p.setFaqTopicId(row.faqTopicId());
      p.setProductName(names.get(i));
      p.setProductCode("PM2|" + hash);
      p.setConfigurationHash(codes.configurationHash(p.getProductCode()));
      p.setStudioIdentity(hash);
      p.setCatalogCode(codes.newCatalogCode(p.getProductCode()));
      p.setQrPublicToken(UUID.randomUUID().toString());
      p.setNonStandard(plan.custom());
      p.setStatus(plan.custom() ? ProductMasterStatus.DRAFT : ProductMasterStatus.ACTIVE);
      p.setCreatedBy(actor);
      p.setUpdatedBy(actor);
      p.setStudioDefinitionJson(json.write(v));
      p.setNameTokensJson(json.write(plan.tokens()));
      addComponents(p, v);
      products.saveAndFlush(p);
      if (!plan.custom()) saveQuestions(p,plan.groups().stream().filter(this::extra)
          .map(ProductAttributeGroup::getId).toList(),true);
      categoryMembers.save(p.getId(), request.generation().categoryMembers() == null ? Map.of() : request.generation().categoryMembers());
      p.setStudioProcessJson(json.write(ProductStudioArithmetic.confirmation(defaultProcess(v), row.confirmationMessage())));
      bindInputFiles(v, actor);
      assets.attach("PRODUCT", p.getId(), row.assetIds(), actor);
      if (row.initialStock() > 0)
        inventory.recordInitialStock(p.getId(), row.initialStock(), "제품 자동생성 최초재고", actor);
      ids.add(p.getId());
    }
    products.flush();
    seriesOrder.synchronize(plan.custom());
    return ids;
  }

  private void validateMetadata(BigDecimal hours, BigDecimal price, Long faq, boolean custom) {
    if (hours == null
        || hours.signum() < 0
        || hours.scale() > 3
        || hours.compareTo(new BigDecimal("1000000")) > 0)
      throw new IllegalArgumentException("생산기간은 0~1,000,000일, 소수 3자리까지 입력해 주세요. 예: 1.5일은 고객 테스트에 36시간으로 표시됩니다.");
    if (!custom) validateUnitPrice(price);
    if (faq != null && !faqTopics.existsById(faq))
      throw new IllegalArgumentException("FAQ 주제를 다시 선택해주세요.");
  }

  private void requireNoActuals(ProductMaster p) {
    if (actuals.existsByProductId(p.getId()))
      throw new IllegalStateException(
          "소속 실 제품이 있어 원제품의 구성 및 프로세스를 수정할 수 없습니다. 제품복사로 새 제품을 생성하거나 실 제품을 모두 삭제한 뒤 수정해 주세요.");
  }

  private static void validateName(String name) {
    if (name == null || name.isBlank() || name.length() > 160)
      throw new IllegalArgumentException("제품명은 1~160자여야 합니다.");
  }

  private void addComponents(ProductMaster p, List<Variant> selected) {
    int sort = 0;
    for (Variant variant : selected) {
      ProductAttributeGroup g = attributes.require(variant.groupId());
      if (extra(g)) continue;
      List<Long> ids =
          list(variant.valueIds()).isEmpty() ? Collections.singletonList(null) : variant.valueIds();
      for (Long id : ids) {
        ProductComponent c = new ProductComponent();
        c.setGroup(g);
        c.setSortOrder(sort++);
        if (id != null) c.setValue(values.findById(id).orElseThrow());
        p.addComponent(c);
      }
      if (!g.isNonStandard() && !choice(attributes.control(g)))
        for (var field : map(variant.inputs()).entrySet()) {
          ProductStudioInput input = new ProductStudioInput();
          input.setProduct(p);
          input.setGroup(g);
          input.setFieldKey(field.getKey());
          if (attributes.control(g) == Control.NUMBER)
            input.setNumberValue(number(field.getValue()));
          else if (attributes.control(g) == Control.TEXT
              || attributes.control(g) == Control.TEXTAREA)
            input.setTextValue(String.valueOf(field.getValue()));
          p.getStudioInputs().add(input);
        }
    }
  }

  /** Keep persisted component ordering aligned with the product-local process order. */
  private void alignComponentOrder(ProductMaster product, List<Variant> ordered) {
    Map<Long, Integer> positions = new HashMap<>();
    for (int i = 0; i < ordered.size(); i++) positions.put(ordered.get(i).groupId(), i);
    product.getComponents().sort(Comparator.comparingInt(c -> positions.get(c.getGroup().getId())));
    for (int i = 0; i < product.getComponents().size(); i++)
      product.getComponents().get(i).setSortOrder(i);
  }

  private record CopySetup(List<Variant> variants, Set<Long> groupIds,
      ProductStudioCopyPolicy.Plan dependencies, Process process) {}

  public record ProductCopyPlan(boolean branchesAllowed, boolean pricingAllowed,
      List<String> branchReasons, List<String> pricingReasons, List<String> warnings,
      int retainedQuestions, int removedRules, int removedNumberCases, int removedLimits, int removedNotices) {}

  private CopySetup copySetup(ProductMaster source, List<Variant> fixed, List<Long> includedGroupIds,
      boolean copyOptions, boolean copyBranches) {
    if (fixed == null
        || fixed.size() != 3
        || fixed.stream()
            .anyMatch(
                v -> v == null || v.groupId() == null
                    || !ProductStudioAttributeService.BASE.contains(
                        attributes.require(v.groupId()).getSystemRole().name())))
      throw new IllegalArgumentException("대분류·시리즈는 각각 하나, 중분류는 해당 항목을 하나 이상 선택해 주세요.");
    Map<Long, Variant> fixedByGroup = new LinkedHashMap<>();
    for (Variant replacement : fixed)
      if (fixedByGroup.putIfAbsent(replacement.groupId(), replacement) != null)
        throw new IllegalArgumentException("필수 세 그룹을 중복 없이 각각 한 번씩 선택해 주세요.");
    List<Variant> sourceVariants = variants(source);
    Set<Long> sourceFixedGroups = sourceVariants.stream()
        .filter(v -> ProductStudioAttributeService.BASE.contains(
            attributes.require(v.groupId()).getSystemRole().name()))
        .map(Variant::groupId).collect(Collectors.toSet());
    if (!sourceFixedGroups.equals(fixedByGroup.keySet()))
      throw new IllegalArgumentException("원제품의 대분류·중분류·시리즈에서 값을 각각 선택해 주세요.");
    Set<Long> optionalGroups = sourceVariants.stream().map(Variant::groupId)
        .filter(groupId -> !sourceFixedGroups.contains(groupId)).collect(Collectors.toSet());
    Set<Long> included = includedGroupIds == null ? new LinkedHashSet<>(optionalGroups)
        : new LinkedHashSet<>(includedGroupIds);
    if (included.contains(null) || !optionalGroups.containsAll(included)
        || includedGroupIds != null && included.size() != includedGroupIds.size())
      throw new IllegalArgumentException("복사할 질문은 원제품의 비필수 그룹에서 중복 없이 선택해 주세요.");
    List<Variant> merged = sourceVariants.stream()
        .filter(v -> sourceFixedGroups.contains(v.groupId()) || included.contains(v.groupId()))
        .map(v -> fixedByGroup.getOrDefault(v.groupId(), v)).toList();
    Set<Long> copiedIds = merged.stream().map(Variant::groupId).collect(Collectors.toSet());
    Process original = readProcess(source), defaults = defaultProcess(merged);
    ProductStudioCopyPolicy.Plan dependencies = ProductStudioCopyPolicy.plan(original, copiedIds);
    Process projected = ProductStudioCopyPolicy.project(original, copiedIds, copyOptions,
        copyBranches && dependencies.branchesAllowed(), defaults);
    ProductMaster temporary = new ProductMaster();
    temporary.setStudioDefinitionJson(json.write(merged));
    projected = remapCopyProcess(projected, fixedAnswers(source), fixedAnswers(temporary));
    projected = normalizeProcess(temporary, projected);
    return new CopySetup(merged, copiedIds, dependencies, projected);
  }

  public ProductCopyPlan previewProductCopy(Long id, List<Variant> fixed, List<Long> includedGroupIds,
      Long sourceVersion, boolean copyOptions, boolean copyBranches) {
    ProductMaster source = require(id);
    if (!source.isNonStandard()) throw new IllegalArgumentException("비규격 제품만 복사할 수 있습니다.");
    ProductStudioAttributeService.version(sourceVersion, source.getRowVersion());
    return productCopyPlan(source, copySetup(source, fixed, includedGroupIds, copyOptions, copyBranches),
        copyOptions, copyBranches);
  }

  private ProductCopyPlan productCopyPlan(ProductMaster source, CopySetup setup,
      boolean copyOptions, boolean copyBranches) {
    var dependencies = setup.dependencies();
    List<String> branchReasons = new ArrayList<>(dependencies.branchReasons());
    if (!copyOptions) branchReasons.add("비규격 옵션·입력조건을 함께 선택해야 분기를 복사할 수 있습니다.");
    List<String> priceReasons = new ArrayList<>();
    if (!copyOptions || !copyBranches || !dependencies.branchesAllowed())
      priceReasons.add("옵션·입력조건과 유효한 프로세스 분기를 함께 선택해야 가격계산식을 복사할 수 있습니다.");
    ProductMaster temporary = new ProductMaster();
    temporary.setStudioDefinitionJson(json.write(setup.variants()));
    priceReasons.addAll(pricing.getObject().productCopyIssues(source, setup.process(), fixedAnswers(temporary)));
    List<String> warnings = new ArrayList<>();
    if (copyOptions) warnings.addAll(dependencies.optionWarnings());
    if (!Objects.equals(canonical(variants(source)), canonical(setup.variants())))
      warnings.add("원제품과 그룹 또는 필수 분류 선택값이 달라 ‘등록중’으로 복사합니다. 삭제된 연결과 질문 순서를 확인하고 검증·등록완료 후 사용해 주세요.");
    return new ProductCopyPlan(branchReasons.isEmpty(), priceReasons.isEmpty(), List.copyOf(branchReasons),
        List.copyOf(priceReasons), List.copyOf(warnings), dependencies.retainedQuestions(),
        dependencies.removedRules(), dependencies.removedNumberCases(), dependencies.removedLimits(), dependencies.removedNotices());
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ProductView copyProduct(Long id, String name, List<Variant> fixed, String actor) {
    return copyProduct(id, name, fixed, null, null, false, actor);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ProductView copyProduct(Long id, String name, List<Variant> fixed,
      List<Long> includedGroupIds, Long sourceVersion, String actor) {
    return copyProduct(id, name, fixed, includedGroupIds, sourceVersion, false, actor);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ProductView copyProduct(Long id, String name, List<Variant> fixed,
      List<Long> includedGroupIds, Long sourceVersion, boolean copyPricing, String actor) {
    return copyProduct(id, name, fixed, includedGroupIds, sourceVersion, true, true, copyPricing, true, actor);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ProductView copyProduct(Long id, String name, List<Variant> fixed,
      List<Long> includedGroupIds, Long sourceVersion, boolean copyOptions, boolean copyBranches,
      boolean copyPricing, boolean copyTestAnswers, String actor) {
    return copyProduct(id, name, fixed, includedGroupIds, sourceVersion, copyOptions, copyBranches,
        copyPricing, copyTestAnswers, null, actor);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ProductView copyProduct(Long id, String name, List<Variant> fixed,
      List<Long> includedGroupIds, Long sourceVersion, boolean copyOptions, boolean copyBranches,
      boolean copyPricing, boolean copyTestAnswers, Map<Long,List<Long>> members, String actor) {
    if (sourceVersion == null)
      throw new IllegalArgumentException("원제품의 최신 구성을 확인할 수 있도록 복사 창을 다시 열어 주세요.");
    ProductMaster source = products.findForUpdate(id).orElseThrow();
    ProductStudioAttributeService.version(sourceVersion, source.getRowVersion());
    if (!source.isNonStandard()) throw new IllegalArgumentException("비규격 제품만 복사할 수 있습니다.");
    validateName(name);
    CopySetup setup = copySetup(source, fixed, includedGroupIds, copyOptions, copyBranches);
    List<Variant> merged = new ArrayList<>(setup.variants());
    // Source metadata also participates in dependency/price validation; serialize its shared edits.
    lockCustomGroups(variants(source));
    merged = validateVariants(merged, true);
    setup = copySetup(source, fixed, includedGroupIds, copyOptions, copyBranches);
    ProductCopyPlan plan = productCopyPlan(source, setup, copyOptions, copyBranches);
    if (copyBranches && !plan.branchesAllowed())
      throw new IllegalArgumentException("프로세스 분기를 복사할 수 없습니다. " + String.join(" / ", plan.branchReasons()));
    if (copyPricing && !plan.pricingAllowed())
      throw new IllegalArgumentException("가격계산식을 복사할 수 없습니다. " + String.join(" / ", plan.pricingReasons()));
    String hash = codes.newNonStandardIdentity();
    ProductMaster p = new ProductMaster();
    p.setNonStandard(true);
    p.setProductName(name.trim());
    p.setProductCode("PM2|" + hash);
    p.setConfigurationHash(codes.configurationHash(p.getProductCode()));
    p.setStudioIdentity(hash);
    p.setCatalogCode(codes.newCatalogCode(p.getProductCode()));
    p.setQrPublicToken(UUID.randomUUID().toString());
    p.setCreatedBy(actor);
    p.setUpdatedBy(actor);
    p.setDescription(source.getDescription());
    p.setProductionHours(source.getProductionHours());
    p.setFaqTopicId(source.getFaqTopicId());
    p.setStudioDefinitionJson(json.write(merged));
    Set<Long> copiedGroupIds = merged.stream().map(Variant::groupId).collect(Collectors.toSet());
    p.setSummaryOptionsJson(json.write(json.list(source.getSummaryOptionsJson(), SummaryOption.class).stream()
        .filter(option -> copiedGroupIds.contains(option.groupId())).toList()));
    p.setNameTokensJson(json.write(json.list(source.getNameTokensJson(), NameToken.class).stream()
        .filter(token -> copiedGroupIds.contains(token.groupId())).toList()));
    p.setStatus(ProductMasterStatus.DRAFT);
    // Every copy is independent; no formula survives an incompatible selection.
    p.setStudioPriceJson(null);
    p.setCurrentStock(0);
    p.setLegacyUnallocatedStock(0);
    addComponents(p, merged);
    products.saveAndFlush(p);
    orderCompanies.copy(source.getId(), p.getId(), actor);
    if (members == null) {
      categoryMembers.copy(source.getId(), p.getId());
      categoryMembers.save(p.getId(), categoryMembers.assigned(p.getId()));
    } else {
      categoryMembers.save(p.getId(), members);
    }
    // The JSON is stored on the new product. Question/option keys are scoped to that product,
    // so retaining them preserves every internal branch without sharing editable option rows.
    Process retainedProcess = setup.process();
    String copiedProcess =
        assets.copyOwned(
            "PROCESS", source.getId(), p.getId(), json.write(retainedProcess), actor,
            processAssetIds(retainedProcess));
    p.setStudioProcessJson(copiedProcess);
    p.setStudioProcessJson(json.write(normalizeProcess(p, readProcess(p))));
    // Detach cloned files belonging only to excluded questions. Original files are untouched.
    assets.attach("PROCESS", p.getId(), processAssetIds(readProcess(p)), actor);
    assets.copyOwned("PRODUCT", source.getId(), p.getId(), null, actor);
    boolean unchangedComposition = Objects.equals(canonical(variants(source)), canonical(merged));
    if (copyOptions && copyBranches && unchangedComposition && source.getStatus() != ProductMasterStatus.DRAFT) {
      Validation validation = validateProcess(p, readProcess(p));
      if (validation.valid() && validation.exhaustive()) p.setStatus(ProductMasterStatus.ACTIVE);
    }
    if (copyPricing) pricing.getObject().copySelectedPricingToNewProduct(source, p, retainedProcess, copyTestAnswers, actor);
    products.flush();
    seriesOrder.synchronize(true);
    return view(p, true);
  }

  private Process remapCopyProcess(Process copied, Map<String, Answer> oldFixed, Map<String, Answer> newFixed) {
    List<Question> questions = copied.questions().stream().map(q -> new Question(q.key(), q.groupId(), q.labels(),
        q.control(), q.fixed(), q.visible(), q.required(), q.requireRule(), q.question(), q.guide(), q.choices(),
        q.fields(), q.assetIds(), list(q.numberCases()).stream().map(n -> new NumberCase(n.key(), n.name(),
            list(n.conditions()).stream().map(c -> remapFixedCondition(c, oldFixed, newFixed)).toList(), n.guide(), n.helpDisplay())).toList(), q.preset(), q.helpDisplay())).toList();
    return new Process(copied.schemaVersion(), questions, list(copied.rules()).stream()
        .map(r -> new Rule(r.key(), r.name(), r.match(), list(r.conditions()).stream()
            .map(c -> remapFixedCondition(c, oldFixed, newFixed)).toList(), r.actions())).toList(),
        list(copied.inputLimits()).stream().map(l -> new InputLimit(l.key(), l.name(), l.targetKey(),
            l.fieldKeys(), l.aggregation(), l.min(), l.max(), l.sourceKey(), list(l.cases()).stream()
                .map(c -> new LimitCase(c.key(), c.name(), list(c.conditions()).stream()
                    .map(v -> remapFixedCondition(v, oldFixed, newFixed)).toList(), c.min(), c.max())).toList(), l.equalTo())).toList(),
        list(copied.notices()).stream().map(n -> new InputNotice(n.key(), n.targetKey(), n.fieldKey(), n.message(), n.mode(),
            list(n.conditions()).stream().map(c -> remapFixedCondition(c, oldFixed, newFixed)).toList(), n.helpDisplay())).toList(), copied.confirmationMessage(), copied.diagrams());
  }

  private Condition remapFixedCondition(
      Condition c, Map<String, Answer> previous, Map<String, Answer> current) {
    if (!previous.containsKey(c.groupKey()) || !current.containsKey(c.groupKey())
        || list(c.choiceKeys()).isEmpty()) return c;
    List<String> before = list(previous.get(c.groupKey()).choices());
    List<String> after = list(current.get(c.groupKey()).choices());
    return new Condition(c.groupKey(), c.fieldKey(), c.operator(),
        c.choiceKeys().stream().map(key -> {
          int index = before.indexOf(key);
          return index >= 0 && index < after.size() ? after.get(index) : key;
        }).toList(), c.text(), c.lower(), c.upper(), c.lowerInclusive(), c.upperInclusive());
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void deleteProduct(Long id) {
    deletions.deleteProduct(id);
  }

  public ProductMaster require(Long id) {
    return products.findById(id).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
  }

  public List<Variant> variants(ProductMaster p) {
    return json.list(p.getStudioDefinitionJson(), Variant.class);
  }

  public record CategoryUpdate(long version,List<Long> valueIds,Map<Long,List<Long>> members) {}

  @Transactional
  public void updateCategories(long id, CategoryUpdate edit, String actor) {
    ProductMaster product = products.findForUpdate(id).orElseThrow();
    ProductStudioAttributeService.version(edit.version(), product.getRowVersion());
    List<Variant> old = variants(product);
    Variant category = old.stream().filter(v -> attributes.require(v.groupId()).getSystemRole() == ProductAttributeRole.SUBCATEGORY)
        .findFirst().orElseThrow(() -> new IllegalArgumentException("중분류 그룹이 없는 제품입니다."));
    List<Long> ids = List.copyOf(edit.valueIds());
    if (ids.isEmpty() || new HashSet<>(ids).size()!=ids.size()) throw new IllegalArgumentException("중분류를 중복 없이 선택해 주세요.");
    if (!new HashSet<>(category.valueIds()).equals(new HashSet<>(ids))) {
      ProductAttributeGroup group = attributes.require(category.groupId());
      Set<Long> available = group.getValues().stream().filter(v -> v.isActive() || category.valueIds().contains(v.getId()))
          .map(ProductAttributeValue::getId).collect(Collectors.toSet());
      if (!available.containsAll(ids)) throw new IllegalArgumentException("사용할 수 없는 중분류가 포함되어 있습니다.");
      Variant replacement = new Variant(group.getId(),ids,Map.of());
      List<Variant> selected = old.stream().map(v -> v.groupId().equals(group.getId()) ? replacement : v).toList();
      Process before = readProcess(product);
      Map<String,Answer> previousFixed = fixedAnswers(product);
      if (!product.isNonStandard()) {
        String hash = identity(selected,false);
        ProductMaster duplicate = duplicates(List.of(hash)).get(hash);
        if (duplicate!=null && !duplicate.getId().equals(id)) throw new IllegalStateException("같은 구성이 이미 등록되어 있습니다. 제품 #" + duplicate.getId());
        product.setStudioIdentity(hash);
        product.setProductCode("PM2|" + hash);
        product.setConfigurationHash(codes.configurationHash(product.getProductCode()));
      }
      product.getComponents().removeIf(c -> c.getGroup().getId().equals(group.getId()));
      products.flush();
      addComponents(product,List.of(replacement));
      int order=0;
      for (Variant variant:selected) for (ProductComponent c:product.getComponents())
        if (variant.groupId().equals(c.getGroup().getId())) c.setSortOrder(order++);
      Question updated = defaultProcess(List.of(replacement)).questions().get(0);
      Process after = new Process(before.schemaVersion(),before.questions().stream().map(q -> q.groupId().equals(group.getId()) ? updated : q).toList(),
          before.rules(),before.inputLimits(),before.notices(),before.confirmationMessage(), before.diagrams());
      product.setStudioDefinitionJson(json.write(selected));
      product.setStudioProcessJson(json.write(after));
      if (product.getStatus()!=ProductMasterStatus.DRAFT) {
        Validation check=validateProcess(product,after);
        if (!check.valid() || !check.exhaustive()) throw new IllegalArgumentException("중분류 변경과 기존 질문 연결이 충돌합니다. " + check.issues());
      } else if (list(before.rules()).stream().flatMap(r -> list(r.conditions()).stream()).anyMatch(c -> updated.key().equals(c.groupKey())))
        throw new IllegalStateException("중분류를 사용하는 분기가 있습니다. 구성 수정에서 분기 연결을 확인해 주세요.");
      pricing.getObject().reclassify(product,before,after,previousFixed,updated.key());
      for (ProductActual actual : actuals.findByProductIdOrderByIdDesc(id)) {
        Map<String,Answer> answers=json.read(actual.getAnswersJson(),new com.fasterxml.jackson.core.type.TypeReference<Map<String,Answer>>(){});
        answers.put(updated.key(), fixedAnswers(product).get(updated.key()));
        Evaluation result=ProductStudioEngine.evaluate(after,answers);
        if(!result.complete() || !Objects.equals(result.answers(),answers) && !json.write(ProductStudioExtensionService.canonicalSpec(result.answers(),json))
            .equals(json.write(ProductStudioExtensionService.canonicalSpec(answers,json))))
          throw new IllegalStateException("실 제품 #" + actual.getId() + "의 기존 사양에 영향을 주는 중분류 변경입니다.");
        actual.setAnswersJson(json.write(result.answers()));
        actual.setSpecHash(codes.configurationHash(json.write(ProductStudioExtensionService.canonicalSpec(result.answers(),json))));
      }
    }
    product.setUpdatedBy(actor);
    product.setUpdatedAt(LocalDateTime.now());
    products.flush();
    categoryMembers.save(id,Objects.requireNonNull(edit.members()));
  }

  @Transactional
  public ProductView saveSummary(Long id, SummaryEdit edit, String actor) {
    ProductMaster product = require(id);
    if (edit == null || edit.version() != product.getRowVersion()) throw new IllegalArgumentException("제품이 변경되었습니다. 다시 조회해 주세요.");
    Set<Long> groups = variants(product).stream().map(Variant::groupId).collect(Collectors.toSet());
    Set<String> seen = new HashSet<>();
    if (edit.options() == null || edit.options().size() > groups.size()*3) throw new IllegalArgumentException("요약 설정 개수를 확인해 주세요.");
    for (SummaryOption item : edit.options()) {
      if (item == null || item.role() == null || !Set.of("customer","production","management").contains(item.role())
          || !groups.contains(item.groupId()) || !seen.add(item.role()+"/"+item.groupId()))
        throw new IllegalArgumentException("중복되었거나 제품에 없는 요약 항목입니다.");
    }
    product.setSummaryOptionsJson(json.write(edit.options()));
    product.setUpdatedBy(actor);
    product.setUpdatedAt(LocalDateTime.now());
    products.flush();
    return view(product,true);
  }

  public ProductView detail(Long id) {
    return view(require(id), true);
  }

  /** Same detail DTO with request-local batch loading for the customer storefront. */
  public ProductView customerDetail(Long id) {
    return view(require(id),true,List.of(),null,true);
  }

  public String status(ProductMaster p) {
    if (p.getStatus() == ProductMasterStatus.DRAFT) return "DRAFT";
    if (p.getStatus() == ProductMasterStatus.DISCONTINUED) return "DISCONTINUED";
    return p.getCurrentStock() <= 0 ? "OUT_OF_STOCK" : "ACTIVE";
  }

  private ProductView view(ProductMaster p, boolean detailed) {
    return view(p, detailed, List.of());
  }

  private ProductView view(ProductMaster p, boolean detailed, List<Issue> compositionWarnings) {
    return view(p, detailed, compositionWarnings, null);
  }

  private ProductView view(ProductMaster p, boolean detailed, List<Issue> compositionWarnings,
      CompositionReview compositionReview) {
    return view(p,detailed,compositionWarnings,compositionReview,false);
  }

  private ProductView view(ProductMaster p,boolean detailed,List<Issue> compositionWarnings,
      CompositionReview compositionReview,boolean batched) {
    List<Variant> v = variants(p);
    List<GroupView> batchGroups=List.of();
    if (detailed && batched) {
      Map<Long,GroupView> byId=attributes.customerCatalog(v.stream().map(Variant::groupId).toList()).stream()
          .collect(Collectors.toMap(GroupView::id,g -> g));
      batchGroups=v.stream().map(x -> Optional.ofNullable(byId.get(x.groupId()))
          .orElseThrow(() -> new NoSuchElementException("그룹을 찾을 수 없습니다."))).toList();
    }
    return new ProductView(
        p.getId(),
        p.getRowVersion(),
        p.getProductName(),
        p.getProductCode(),
        p.getCatalogCode(),
        p.getQrPublicToken(),
        p.isNonStandard(),
        status(p),
        p.getStatus() == ProductMasterStatus.DRAFT ? "등록중" : "등록완료",
        p.getCurrentStock(),
        p.getDescription(),
        v,
        json.list(p.getNameTokensJson(), NameToken.class),
        detailed && p.getStudioDefinitionJson() != null
            ? normalizeProcess(p, readProcess(p))
            : null,
        detailed ? assets.owned("PRODUCT", p.getId()) : List.of(),
        detailed ? batched?allProductAssets(p,batchGroups):allProductAssets(p) : List.of(),
        detailed
            ? batched?batchGroups:v.stream().map(x -> attributes.view(attributes.require(x.groupId()))).toList()
            : List.of(),
        p.getProductionHours(),
        p.getUnitPrice(),
        p.getFaqTopicId(),
        actuals.countByProductId(p.getId()),
        p.getLegacyUnallocatedStock(), compositionWarnings, compositionReview, detailed ? json.list(p.getSummaryOptionsJson(), SummaryOption.class) : List.of(),
        detailed && !p.isNonStandard() ? orderQuestions(p) : List.of());
  }

  public ProductPage search(ProductFilter filter) {
    if (filter == null) throw new IllegalArgumentException("검색 조건이 필요합니다.");
    if (filter.minActualCount() != null && filter.minActualCount() < 0
        || filter.maxActualCount() != null && filter.maxActualCount() < 0
        || filter.minActualCount() != null
            && filter.maxActualCount() != null
            && filter.minActualCount() > filter.maxActualCount())
      throw new IllegalArgumentException("실 제품 종류 수의 최소·최대 범위를 확인해주세요.");
    int size = filter.size() == 0 ? 50 : filter.size();
    if (!Set.of(20, 50, 100, 200).contains(size))
      throw new IllegalArgumentException("페이지 크기는 20·50·100·200 중 선택해 주세요.");
    if (text(filter.keyword()).length() > 160
        || map(filter.options()).size() > MAX_QUESTIONS
        || list(filter.customGroups()).size() > MAX_QUESTIONS)
      throw new IllegalArgumentException("검색 조건이 너무 많거나 깁니다.");
    Specification<ProductMaster> spec =
        (root, query, b) -> {
          List<jakarta.persistence.criteria.Predicate> where = new ArrayList<>();
          where.add(b.equal(root.get("nonStandard"), filter.nonStandard()));
          if (ProductMaster.class.equals(query.getResultType())) {
            var ordered=query.from(ProductDisplayOrder.class);
            where.add(b.equal(root.get("id"),ordered.get("id")));
            query.orderBy(b.asc(ordered.get("categorySort")),b.asc(ordered.get("categoryId")),
                b.asc(ordered.get("position")),b.desc(root.get("id")));
          }
          if (filter.minActualCount() != null || filter.maxActualCount() != null) {
            var count = query.subquery(Long.class);
            var child = count.from(ProductActual.class);
            count.select(b.count(child)).where(b.equal(child.get("product"), root));
            if (filter.minActualCount() != null) where.add(b.ge(count, filter.minActualCount()));
            if (filter.maxActualCount() != null) where.add(b.le(count, filter.maxActualCount()));
          }
          if (!text(filter.keyword()).isBlank())
            where.add(
                b.like(
                    b.lower(root.get("productName")),
                    "%"
                        + filter
                            .keyword()
                            .trim()
                            .toLowerCase(Locale.ROOT)
                            .replace("\\", "\\\\")
                            .replace("%", "\\%")
                            .replace("_", "\\_")
                        + "%",
                    '\\'));
          if (!text(filter.status()).isBlank())
            switch (filter.status()) {
              case "DRAFT" -> where.add(b.equal(root.get("status"), ProductMasterStatus.DRAFT));
              case "DISCONTINUED" ->
                  where.add(b.equal(root.get("status"), ProductMasterStatus.DISCONTINUED));
              case "ACTIVE", "OUT_OF_STOCK" -> {
                where.add(b.equal(root.get("status"), ProductMasterStatus.ACTIVE));
                where.add(
                    filter.status().equals("ACTIVE")
                        ? b.gt(root.get("currentStock"), 0)
                        : b.le(root.get("currentStock"), 0));
              }
              default -> throw new IllegalArgumentException("제품 상태 검색값을 확인해 주세요.");
            }
          for (var entry : map(filter.options()).entrySet())
            if (!list(entry.getValue()).isEmpty()) {
              if (entry.getValue().size() > 200)
                throw new IllegalArgumentException("그룹별 옵션 검색은 최대 200개입니다.");
              var sub = query.subquery(Long.class);
              var c = sub.from(ProductComponent.class);
              sub.select(c.get("id"));
              sub.where(
                  b.equal(c.get("product").get("id"), root.get("id")),
                  b.equal(c.get("group").get("id"), entry.getKey()),
                  c.get("value").get("id").in(entry.getValue()));
              where.add(b.exists(sub));
            }
          if (list(filter.inputs()).size() > 80)
            throw new IllegalArgumentException("입력 필터는 최대 80개입니다.");
          for (InputFilter input : list(filter.inputs())) {
            if (input == null
                || input.groupId() == null
                || text(input.fieldKey()).isBlank()
                || text(input.contains()).length() > 500)
              throw new IllegalArgumentException("입력 검색 조건을 확인해 주세요.");
            if (input.min() != null
                && input.max() != null
                && input.min().compareTo(input.max()) > 0)
              throw new IllegalArgumentException("검색 최소값은 최대값보다 클 수 없습니다.");
            if (input.min() == null && input.max() == null && text(input.contains()).isBlank())
              continue;
            var sub = query.subquery(Long.class);
            var row = sub.from(ProductStudioInput.class);
            sub.select(row.get("id"));
            List<jakarta.persistence.criteria.Predicate> constraints = new ArrayList<>();
            constraints.add(b.equal(row.get("product").get("id"), root.get("id")));
            constraints.add(b.equal(row.get("group").get("id"), input.groupId()));
            constraints.add(b.equal(row.get("fieldKey"), input.fieldKey()));
            if (input.min() != null) constraints.add(b.ge(row.get("numberValue"), input.min()));
            if (input.max() != null) constraints.add(b.le(row.get("numberValue"), input.max()));
            if (!text(input.contains()).isBlank())
              constraints.add(
                  b.like(
                      b.lower(row.get("textValue")),
                      "%"
                          + input
                              .contains()
                              .toLowerCase(Locale.ROOT)
                              .replace("\\", "\\\\")
                              .replace("%", "\\%")
                              .replace("_", "\\_")
                          + "%",
                      '\\'));
            sub.where(constraints.toArray(jakarta.persistence.criteria.Predicate[]::new));
            where.add(b.exists(sub));
          }
          for (Long group : list(filter.customGroups())) {
            var sub = query.subquery(Long.class);
            var c = sub.from(ProductComponent.class);
            sub.select(c.get("id"));
            sub.where(
                b.equal(c.get("product").get("id"), root.get("id")),
                b.equal(c.get("group").get("id"), group),
                b.isTrue(c.get("group").get("nonStandard")));
            where.add(b.exists(sub));
          }
          return b.and(where.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    int page = Math.max(0, filter.page());
    var result =
        products.findAll(spec, PageRequest.of(page, size));
    if (page > 0 && result.getTotalPages() <= page) {
      page = Math.max(0, result.getTotalPages() - 1);
      result =
          products.findAll(spec, PageRequest.of(page, size));
    }
    return new ProductPage(
        result.getContent().stream().map(p -> view(p, false)).toList(),
        result.getTotalElements(),
        result.getTotalPages(),
        page,
        size);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ProductView update(Long id, ProductEdit edit, String actor) {
    if (edit == null) throw new IllegalArgumentException("제품 수정 정보가 필요합니다.");
    ProductMaster p =
        products.findForUpdate(id).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    ProductStudioAttributeService.version(edit.version(), p.getRowVersion());
    if (p.getStudioDefinitionJson() == null)
      throw new IllegalStateException("기존 제품은 기존 상세 화면에서 수정해 주세요. 코드와 재고 이력을 보존합니다.");
    if (!Set.of("ACTIVE", "OUT_OF_STOCK", "DISCONTINUED", "DRAFT").contains(text(edit.status())))
      throw new IllegalArgumentException("제품 상태를 확인해 주세요.");
    validateName(edit.productName());
    if (text(edit.description()).length() > 1000)
      throw new IllegalArgumentException("제품 설명은 최대 1,000자입니다.");
    if (actuals.existsByProductId(p.getId())) {
      // Concrete child codes refer to this exact definition. Metadata has no effect on identity.
      if (!json.write(canonical(variants(p))).equals(json.write(canonical(list(edit.variants()))))
          || !json.write(json.list(p.getNameTokensJson(), NameToken.class))
              .equals(json.write(list(edit.nameTokens())))
          || !p.getProductName().equals(edit.productName().trim())
          || !status(p).equals(edit.status())
          || !decimalEquals(p.getProductionHours(), edit.productionHours())
          || !decimalEquals(p.getUnitPrice(), edit.unitPrice()))
        throw new IllegalStateException(
            "소속 실 제품이 있어 구성·제품명·프로세스·생산기간·단가는 변경할 수 없습니다. "
                + "현재 설정은 구성/프로세스 보기에서 확인하시고, 수정하려면 제품을 복사하거나 실 제품을 모두 삭제해 주세요. "
                + "설명·FAQ·제품 이미지는 변경할 수 있습니다.");
      validateFaq(edit.faqTopicId());
      p.setDescription(text(edit.description()));
      p.setFaqTopicId(edit.faqTopicId());
      p.setUpdatedBy(actor);
      p.setUpdatedAt(LocalDateTime.now());
      assets.attach("PRODUCT", id, edit.assetIds(), actor);
      products.flush();
      categoryMembers.save(id,edit.categoryMembers());
      return view(p, true);
    }
    List<Variant> requested = new ArrayList<>(list(edit.variants()));
    if (p.isNonStandard()) {
      if (!list(edit.orderQuestionIds()).isEmpty())
        throw new IllegalArgumentException("비규격 제품은 기존 질문 프로세스를 사용해 주세요.");
      lockCustomGroups(requested);
    } else {
      // A client that only edits specification metadata must not erase existing links.
      var ids = edit.orderQuestionIds()==null ? components.orderQuestionIds(id) : edit.orderQuestionIds();
      if (ids.stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("추가 질문 번호를 확인해 주세요.");
      for (Long qid : ids.stream().distinct().sorted().toList()) {
        ProductAttributeGroup group=attributes.require(qid);
        entityManager.lock(group,LockModeType.PESSIMISTIC_READ);
        entityManager.refresh(group);
        if (!extra(group)) throw new IllegalArgumentException("추가정보에는 규격 입력형 그룹만 연결할 수 있습니다.");
      }
      if (requested.stream().anyMatch(v -> v!=null && extra(attributes.require(v.groupId()))))
        throw new IllegalArgumentException("입력형 그룹은 주문 추가정보로 연결해 주세요. 화면을 새로고침해 주세요.");
      for (Long qid : ids) requested.add(new Variant(qid,List.of(),Map.of()));
    }
    List<Variant> selected = validateVariants(requested, p.isNonStandard());
    if (!p.isNonStandard() && edit.orderQuestionIds()!=null) saveQuestions(p,edit.orderQuestionIds(),false);
    pricing.getObject().assertProductChangeAllowed(p, selected);
    List<Long> previousGroupOrder = variants(p).stream().map(Variant::groupId).toList();
    List<Long> selectedGroupOrder = selected.stream().map(Variant::groupId).toList();
    // A composition edit submits the whole visible skeleton order, including additions/removals.
    // Metadata-only saves preserve the independently saved process order.
    boolean compositionReordered = !previousGroupOrder.equals(selectedGroupOrder);
    boolean compositionEdited = compositionReordered
        || !Objects.equals(canonical(variants(p)), canonical(selected));
    Process storedProcess = readProcess(p);
    boolean processChanged = false;
    List<Issue> compositionWarnings = new ArrayList<>();
    CompositionReview compositionReview = null;
    Process nextProcess = null;
    if (p.isNonStandard() && !compositionEdited) {
      // Ordinary name/description/FAQ/file edits do not become blocked composition edits
      // merely because the existing product is still an unfinished draft.
      nextProcess = new Process(2, ProductStudioProcessSubset.mergeQuestions(storedProcess.questions(),
          defaultProcess(selected).questions(), false), storedProcess.rules(), storedProcess.inputLimits(), storedProcess.notices(), storedProcess.confirmationMessage(), storedProcess.diagrams());
      processChanged = !json.write(storedProcess).equals(json.write(nextProcess));
    } else if (p.isNonStandard()) {
      ProductMaster proposedProduct = new ProductMaster();
      proposedProduct.setStudioDefinitionJson(json.write(selected));
      ProductStudioCompositionPolicy.Decision decision = ProductStudioCompositionPolicy.review(
          storedProcess, defaultProcess(selected), compositionReordered, fixedAnswers(p), fixedAnswers(proposedProduct));
      compositionReview = decision.review();
      // Keep the compatibility field limited to rejected changes, not normal pending answers.
      if ("BLOCKED".equals(compositionReview.outcome()) || "KEPT_ORDER".equals(compositionReview.outcome()))
        compositionWarnings.addAll(compositionReview.issues());
      if (decision.blocked()) return view(p, true, compositionWarnings, compositionReview);
      nextProcess = decision.process();
      if ("KEPT_ORDER".equals(compositionReview.outcome())) {
        Map<Long, Variant> selectedByGroup = selected.stream().collect(Collectors.toMap(Variant::groupId, v -> v));
        selected = nextProcess.questions().stream().map(q -> selectedByGroup.get(q.groupId())).toList();
      }
      processChanged = !json.write(storedProcess).equals(json.write(nextProcess));
    }

    boolean custom = p.isNonStandard();
    validateMetadata(edit.productionHours(), edit.unitPrice(), edit.faqTopicId(), custom);
    p.setProductionHours(edit.productionHours());
    p.setUnitPrice(custom ? null : edit.unitPrice());
    p.setFaqTopicId(edit.faqTopicId());
    if (custom != p.isNonStandard())
      throw new IllegalArgumentException("규격·비규격 제품 유형을 변경할 수 없습니다.");
    String hash = identity(selected, custom);
    ProductMaster duplicate = custom ? null : duplicates(List.of(hash)).get(hash);
    if (duplicate != null && !duplicate.getId().equals(id))
      throw new IllegalStateException(
          "동일한 제품이 있습니다: " + duplicate.getProductName() + " (#" + duplicate.getId() + ")");
    // Custom identity/code stays stable; compare definitions to detect a configuration edit.
    String previousHash = custom ? identity(variants(p), true) : p.getStudioIdentity();
    if (!hash.equals(previousHash)
        || !previousGroupOrder.equals(selected.stream().map(Variant::groupId).toList())) {
      // Inventory remains tied to the same product ID; record a complete before/after specification
      // audit.
      ProductStudioAudit audit = new ProductStudioAudit();
      audit.setProduct(p);
      audit.setBeforeJson(p.getStudioDefinitionJson());
      audit.setAfterJson(json.write(selected));
      audit.setActor(actor);
      audit.setCreatedAt(LocalDateTime.now());
      entityManager.persist(audit);
      p.getComponents().clear();
      p.getStudioInputs().clear();
      products.flush();
      addComponents(p, selected);
      if (!custom) {
        p.setStudioIdentity(hash);
        p.setProductCode("PM2|" + hash);
        p.setConfigurationHash(codes.configurationHash(p.getProductCode()));
      }
    }
    List<ProductAttributeGroup> groups =
        selected.stream().map(v -> attributes.require(v.groupId())).toList();
    List<NameToken> tokens = validateTokens(edit.nameTokens(), groups);
    p.setStudioDefinitionJson(json.write(selected));
    p.setNameTokensJson(json.write(tokens));
    p.setProductName(edit.productName().trim());
    p.setDescription(text(edit.description()));
    boolean retainsPricedOrder = false;
    if (!custom) p.setStudioProcessJson(json.write(ProductStudioArithmetic.confirmation(defaultProcess(selected),
        edit.confirmationMessage() == null ? readProcess(p).confirmationMessage() : edit.confirmationMessage())));
    else {
      Process proposed = nextProcess;
      retainsPricedOrder = pricing.getObject().isMediaOnlyProcessChange(p, proposed);
      pricing.getObject().reconcileProcessMedia(p, proposed);
      p.setStudioProcessJson(json.write(proposed));
    }
    if (custom && ((processChanged && !retainsPricedOrder)
        || compositionReview != null && "APPLIED_DRAFT".equals(compositionReview.outcome())))
      p.setStatus(ProductMasterStatus.DRAFT);
    else if ("DISCONTINUED".equals(edit.status())) p.setStatus(ProductMasterStatus.DISCONTINUED);
    else if (p.getStatus() != ProductMasterStatus.DRAFT) {
      if (custom) {
        Validation check = validateProcess(p, readProcess(p));
        if (!check.valid() || !check.exhaustive()) throw new IllegalArgumentException("질문 프로세스 전체 검증 후 사용중으로 변경해 주세요.");
      }
      p.setStatus(ProductMasterStatus.ACTIVE);
    }
    bindInputFiles(selected, actor);
    if (custom) assets.attach("PROCESS", id, processAssetIds(readProcess(p)), actor);
    p.setUpdatedBy(actor);
    p.setUpdatedAt(LocalDateTime.now());
    assets.attach("PRODUCT", id, edit.assetIds(), actor);
    products.flush();
    seriesOrder.synchronize(p.isNonStandard());
    categoryMembers.save(id,edit.categoryMembers() == null ? categoryMembers.assigned(id) : edit.categoryMembers());
    if (compositionReview != null && p.getStatus() == ProductMasterStatus.DRAFT && processChanged
        && !compositionReview.processRequired())
      compositionReview = new CompositionReview(compositionReview.outcome(), true,
          compositionReview.existingFlowValidated(), compositionReview.scenarios(),
          compositionReview.pendingGroupIds(), compositionReview.issues());
    return view(p, true, compositionWarnings, compositionReview);
  }

  private static boolean decimalEquals(BigDecimal a, BigDecimal b) {
    return a == null ? b == null : b != null && a.compareTo(b) == 0;
  }

  private void validateFaq(Long topicId) {
    if (topicId != null && !faqTopics.existsById(topicId))
      throw new IllegalArgumentException("FAQ 주제를 다시 선택해주세요.");
  }

  /** Price-only edit keeps specifications, identity, stock and historical orders untouched. */
  @Transactional
  public ProductView updateUnitPrice(Long id, Long version, BigDecimal unitPrice, String actor) {
    ProductMaster p = products.findForUpdate(id)
        .orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    ProductStudioAttributeService.version(version, p.getRowVersion());
    if (p.isNonStandard())
      throw new IllegalArgumentException("비규격 제품은 가격계산식에서 항의 금액·단가·가격표를 수정해 주세요.");
    validateUnitPrice(unitPrice);
    p.setUnitPrice(unitPrice);
    p.setUpdatedBy(actor);
    p.setUpdatedAt(LocalDateTime.now());
    products.flush();
    return view(p, true);
  }

  private static void validateUnitPrice(BigDecimal price) {
    if (price == null || price.signum() < 0 || price.stripTrailingZeros().scale() > 2
        || price.compareTo(new BigDecimal("1000000000000")) > 0)
      throw new IllegalArgumentException("규격 단가는 0~1,000,000,000,000원, 소수 2자리까지 입력해 주세요. 무료는 0을 입력하세요.");
  }

  /** Linking help never changes a saved specification or the identity of its concrete stock. */
  @Transactional
  public ProductView updateFaq(Long id, Long version, Long topicId, String actor) {
    ProductMaster p = products.findForUpdate(id)
        .orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    ProductStudioAttributeService.version(version, p.getRowVersion());
    validateFaq(topicId);
    p.setFaqTopicId(topicId);
    p.setUpdatedBy(actor);
    p.setUpdatedAt(LocalDateTime.now());
    products.flush();
    return view(p, true);
  }

  /** Serialize adding shared custom groups with edits to an as-yet unused group definition. */
  private void lockCustomGroups(List<Variant> selected) {
    selected.stream().filter(Objects::nonNull).map(Variant::groupId).filter(Objects::nonNull)
        .distinct().sorted().forEach(id -> {
          ProductAttributeGroup group = attributes.require(id);
          if (group.isNonStandard()) {
            entityManager.lock(group, LockModeType.PESSIMISTIC_WRITE);
            entityManager.refresh(group);
          }
        });
  }

  private List<Variant> validateVariants(List<Variant> selected, boolean custom) {
    if (selected == null) throw new IllegalArgumentException("제품 사양이 필요합니다.");
    // Generation deliberately uses one option per axis. Detail editing also permits a checkbox
    // group's exact set.
    List<GroupSelection> singles = new ArrayList<>();
    Set<Long> seen = new HashSet<>();
    for (Variant v : selected) {
      if (v == null || !seen.add(v.groupId())) throw new IllegalArgumentException("중복된 그룹입니다.");
      ProductAttributeGroup g = attributes.require(v.groupId());
      if (list(v.valueIds()).size() > 1 && attributes.control(g) != Control.CHECKBOX && g.getSystemRole() != ProductAttributeRole.SUBCATEGORY)
        throw new IllegalArgumentException("하나선택형은 옵션을 하나만 선택합니다.");
      if (ProductStudioAttributeService.BASE.contains(g.getSystemRole().name())
          && (g.getSystemRole() == ProductAttributeRole.SUBCATEGORY ? list(v.valueIds()).isEmpty() : list(v.valueIds()).size() != 1))
        throw new IllegalArgumentException("기본그룹은 옵션을 하나씩 선택합니다.");
      if (attributes.control(g) == Control.CHECKBOX) {
        var chosen = g.getValues().stream().filter(option -> list(v.valueIds()).contains(option.getId())).toList();
        Set<String> keys = chosen.stream().map(ProductAttributeValue::getValueCode).collect(Collectors.toSet());
        for (var option : chosen) if (json.list(option.getExcludedChoicesJson(),String.class).stream().anyMatch(keys::contains))
          throw new IllegalArgumentException(g.getManagementLabel()+" 그룹에 함께 선택할 수 없는 보기가 있습니다.");
      }
      singles.add(new GroupSelection(v.groupId(), v.valueIds(), v.inputs()));
    }
    plan(new GenerateRequest(singles, null, 0, 1, custom));
    List<Variant> normalized = new ArrayList<>();
    for (Variant v : selected) {
      ProductAttributeGroup g = attributes.require(v.groupId());
      if (!custom && extra(g)) continue;
      Map<String, Object> input =
          g.isNonStandard()
              ? Map.of()
              : choice(attributes.control(g)) ? Map.of() : normalizeInputs(g, v.inputs());
      normalized.add(new Variant(v.groupId(), list(v.valueIds()), input));
    }
    return normalized;
  }

  public Process defaultProcess(List<Variant> selected) {
    List<Question> questions = new ArrayList<>();
    for (Variant v : selected) {
      ProductAttributeGroup g = attributes.require(v.groupId());
      Control control = g.getSystemRole() == ProductAttributeRole.SUBCATEGORY ? Control.CHECKBOX : attributes.control(g);
      boolean fixed = !g.isNonStandard();
      List<Choice> choices =
          fixed && choice(control)
              ? g.getValues().stream()
                  .filter(x -> list(v.valueIds()).contains(x.getId()))
                  .map(
                      x ->
                          new Choice(
                              x.getValueCode(),
                              attributes.labelsOf(x),
                              attributes.namePart(x),
                              List.of(),
                              x.getAnswerGuide(), x.getHelpDisplay(), null, null, ProductOptionBadge.read(x.getOptionBadgeJson(), json)))
                  .toList()
              : List.of();
      questions.add(
          new Question(
              g.getGroupCode(),
              g.getId(),
              attributes.labelsOf(g),
              control,
              fixed,
              attributes.asksQuestion(g),
              true,
              false,
              g.getQuestionText(),
              g.getCustomerGuide(),
              choices,
              g.isNonStandard() ? List.of() : attributes.fieldsFor(g),
              List.of(), List.of(), null, g.getHelpDisplay()));
    }
    return new Process(2, questions, List.of());
  }

  private Process readProcess(ProductMaster p) {
    return p.getStudioProcessJson() == null
        ? defaultProcess(variants(p)) : json.read(p.getStudioProcessJson(), Process.class);
  }

  public Map<String, Answer> fixedAnswers(ProductMaster p) {
    Map<String, Answer> fixed = new LinkedHashMap<>();
    for (Variant v : variants(p)) {
      ProductAttributeGroup g = attributes.require(v.groupId());
      if (g.isNonStandard()) continue;
      fixed.put(
          g.getGroupCode(),
          new Answer(
              g.getValues().stream()
                  .filter(x -> list(v.valueIds()).contains(x.getId()))
                  .map(ProductAttributeValue::getValueCode)
                  .toList(),
              map(v.inputs())));
    }
    return fixed;
  }

  private Process normalizeProcess(ProductMaster p, Process process) {
    if (process == null || list(process.questions()).size() != variants(p).size())
      throw new IllegalArgumentException("제품에 등록된 모든 그룹을 한 번씩 포함해야 합니다.");
    Map<Long, Question> expected =
        defaultProcess(variants(p)).questions().stream()
            .collect(Collectors.toMap(Question::groupId, q -> q));
    Set<Long> seen = new HashSet<>();
    List<Question> normalized = new ArrayList<>();
    for (Question q : process.questions()) {
      if (q == null || !seen.add(q.groupId()) || !expected.containsKey(q.groupId()))
        throw new IllegalArgumentException("프로세스에 다른 그룹 또는 중복 그룹이 있습니다.");
      Question original = expected.get(q.groupId());
      if (!original.key().equals(q.key()) || original.control() != q.control()
          && attributes.require(q.groupId()).getSystemRole() != ProductAttributeRole.SUBCATEGORY)
        throw new IllegalArgumentException("그룹 value와 입력 유형을 변경할 수 없습니다.");
      if (original.fixed()) normalized.add(original);
      else
        normalized.add(
            new Question(
                original.key(),
                q.groupId(),
                customerLabels(q.labels()),
                q.control(),
                !attributes.require(q.groupId()).isAskQuestion(),
                attributes.require(q.groupId()).isAskQuestion() && q.visible(),
                q.required(),
                q.requireRule(),
                q.question(),
                q.guide(),
                q.choices(),
                q.fields(),
                q.assetIds(),
                q.numberCases(),
                q.preset(), q.helpDisplay()));
    }
    for (var entry : process.diagrams().entrySet()) {
      Question owner = normalized.stream().filter(q -> q.key().equals(entry.getKey())).findFirst()
          .orElseThrow(() -> new IllegalArgumentException("도면 응답의 질문이 제품에 없습니다."));
      var group = attributes.require(owner.groupId());
      if (owner.control() != Control.NUMBER || owner.fixed() || !group.isNonStandard() || !group.isPriceImpact())
        throw new IllegalArgumentException("웹다이어그램 응답은 고객 질문인 가격영향 비규격 숫자입력 그룹에서만 사용합니다.");
    }
    return new Process(process.schemaVersion(), normalized, list(process.rules()),
        list(process.inputLimits()), list(process.notices()), process.confirmationMessage(), process.diagrams());
  }

  public Validation validateProcess(Long id, Process process) {
    return validateProcess(require(id), process);
  }

  /** Definition checks for the question-editing stage, before visibility relations are complete. */
  public Validation validateProcessStructure(Long id, Process process) {
    try {
      Process normalized = normalizeProcess(require(id), process);
      List<Issue> issues = new ArrayList<>(ProductStudioEngine.structure(normalized));
      if (issues.isEmpty()) issues.addAll(ProductStudioEngine.validateNumberCases(normalized));
      return new Validation(issues.stream().noneMatch(i -> "ERROR".equals(i.severity())), true, 0, issues);
    } catch (IllegalArgumentException ex) {
      return new Validation(false, true, 0,
          List.of(new Issue("ERROR", "PRODUCT", "프로세스", ex.getMessage())));
    }
  }

  private Validation validateProcess(ProductMaster p, Process process) {
    try {
      return ProductStudioEngine.validate(normalizeProcess(p, process), fixedAnswers(p));
    } catch (IllegalArgumentException e) {
      return new Validation(
          false, false, 0, List.of(new Issue("ERROR", "PRODUCT", "프로세스", e.getMessage())));
    }
  }

  /** Safe presentation edit even when actual SKUs lock the process definition. */
  @Transactional
  public ProductView saveOptionBadges(Long id, OptionBadgesSave save, String actor) {
    if (save == null) throw new IllegalArgumentException("뱃지 저장 정보가 필요합니다.");
    ProductMaster p = products.findForUpdate(id).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    ProductStudioAttributeService.version(save.version(),p.getRowVersion());
    if (!p.isNonStandard()) throw new IllegalArgumentException("규격 옵션 뱃지는 공통 그룹·옵션 관리에서 수정해 주세요.");
    Process current = normalizeProcess(p,readProcess(p));
    Process changed = ProductOptionBadge.apply(current,save.badges());
    // Preserves the exact existing pricing identity and every stored actual-product answer.
    if (!ProductPricingCompatibility.fingerprint(current,fixedAnswers(p)).equals(ProductPricingCompatibility.fingerprint(changed,fixedAnswers(p))))
      throw new IllegalStateException("뱃지 외의 프로세스 변경은 저장할 수 없습니다.");
    p.setStudioProcessJson(json.write(changed));p.setUpdatedBy(actor);p.setUpdatedAt(LocalDateTime.now());
    products.flush();
    return view(p,true);
  }

  @Transactional
  public ProductView saveProcess(Long id, ProcessSave save, String actor) {
    if (save == null) throw new IllegalArgumentException("프로세스 저장 정보가 필요합니다.");
    ProductMaster p =
        products.findForUpdate(id).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    ProductStudioAttributeService.version(save.version(), p.getRowVersion());
    if (!p.isNonStandard() || p.getStudioDefinitionJson() == null)
      throw new IllegalArgumentException("비규격 제품에서만 프로세스를 편집합니다.");
    requireNoActuals(p);
    // Shared group price participation cannot be disabled concurrently with installing a diagram.
    if(save.process()!=null && !save.process().diagrams().isEmpty()) save.process().questions().stream()
        .filter(Objects::nonNull).filter(q -> save.process().diagrams().containsKey(q.key()))
        .map(Question::groupId).filter(Objects::nonNull).distinct().sorted().forEach(groupId -> {
          var group=attributes.require(groupId);entityManager.lock(group,LockModeType.PESSIMISTIC_READ);entityManager.refresh(group);
        });
    Process normalized = normalizeProcess(p, save.process());
    boolean retainsPricedProductStatus = pricing.getObject().isMediaOnlyProcessChange(p, normalized)
        && !(save.publish() && p.getStatus() == ProductMasterStatus.DRAFT);
    pricing.getObject().assertProcessChangeAllowed(p, normalized);
    // A draft can contain alternative bundles before their display relations are connected.
    // It remains DRAFT; exhaustive reachability/dependency validation gates publication below.
    if (save.publish()) {
      Validation validation = validateProcess(p, normalized);
      if (!validation.valid() || !validation.exhaustive())
        throw new IllegalArgumentException(
            validation.issues().stream()
                .filter(i -> i.severity().equals("ERROR"))
                .map(Issue::message)
                .limit(10)
                .collect(Collectors.joining(" / ")));
    } else {
      // Drafts may have empty options/fields, but cannot exceed structural payload limits.
      if (normalized.schemaVersion() != 2
          || list(normalized.rules()).size() > MAX_RULES
          || list(normalized.inputLimits()).size() > 200
          || list(normalized.notices()).size() > 200
          || normalized.questions().stream()
              .anyMatch(q -> list(q.choices()).size() > 200 || list(q.fields()).size() > 20))
        throw new IllegalArgumentException("질문/보기/규칙 개수 또는 버전을 확인해 주세요.");
      for (Question q : normalized.questions()) {
        customerLabel(q.labels(), 80);
        fields(q.control(), q.fields(), true);
        if (text(q.question()).length() > 300 || text(q.guide()).length() > 1000)
          throw new IllegalArgumentException("질문 또는 안내 문구가 너무 깁니다.");
        Set<String> keys = new HashSet<>();
        for (Choice c : list(q.choices())) {
          if (c == null
              || c.key() == null
              || !c.key().matches("[A-Za-z0-9_-]{1,80}")
              || !keys.add(c.key()))
            throw new IllegalArgumentException("보기 value가 중복되거나 올바르지 않습니다.");
          labels(c.labels(), 120);
          if (text(c.namePart()).length() > 160)
            throw new IllegalArgumentException("보기 제품명 문자는 최대 160자입니다.");
        }
      }
      for (Rule r : normalized.rules())
        if (r == null
            || list(r.conditions()).size() > 20
            || list(r.actions()).size() > 40
            || list(r.conditions()).stream().anyMatch(Objects::isNull)
            || list(r.actions()).stream().anyMatch(Objects::isNull))
          throw new IllegalArgumentException("커스텀 조건과 결과 형식을 확인해 주세요.");
      for (InputLimit limit : list(normalized.inputLimits()))
        if (limit == null || list(limit.fieldKeys()).size() > 20 || list(limit.cases()).size() > 100
            || list(limit.cases()).stream().anyMatch(c -> c == null
                || list(c.conditions()).size() > 20 || list(c.conditions()).stream().anyMatch(Objects::isNull)))
          throw new IllegalArgumentException("입력제한은 최대 200개, 조건은 제한별 100개·조건식 20개까지입니다.");
      for (InputNotice notice : list(normalized.notices()))
        if (notice == null || text(notice.message()).length() > 2000
            || list(notice.conditions()).size() > 20 || list(notice.conditions()).stream().anyMatch(Objects::isNull))
          throw new IllegalArgumentException("안내메시지는 2,000자·조건식 20개까지 입력할 수 있습니다.");
    }
    assets.attach("PROCESS", id, processAssetIds(normalized), actor);
    // Price terms and test answers remain unchanged for question/option/field media-only edits.
    // Both updates join this transaction; any attachment/process failure rolls everything back.
    pricing.getObject().reconcileProcessMedia(p, normalized);
    // Question order in the product and chatbot is the saved process order; identity ignores it.
    Map<Long, Variant> byGroup =
        variants(p).stream().collect(Collectors.toMap(Variant::groupId, v -> v));
    List<Variant> ordered =
        normalized.questions().stream().map(q -> byGroup.get(q.groupId())).toList();
    p.setStudioDefinitionJson(json.write(ordered));
    alignComponentOrder(p, ordered);
    p.setStudioProcessJson(json.write(normalized));
    // Media-only changes keep registration state. Structural edits follow draft/publish validation.
    if (!retainsPricedProductStatus)
      p.setStatus(save.publish() ? ProductMasterStatus.ACTIVE : ProductMasterStatus.DRAFT);
    p.setUpdatedBy(actor);
    p.setUpdatedAt(LocalDateTime.now());
    products.flush();
    return view(p, true);
  }

  private List<String> processAssetIds(Process process) {
    Set<String> allFiles = new LinkedHashSet<>();
    for (Question q : process.questions()) {
      allFiles.addAll(list(q.assetIds()));
      for (Choice c : list(q.choices())) allFiles.addAll(list(c.assetIds()));
      if (attributes.require(q.groupId()).isNonStandard())
        for (Field f : list(q.fields())) allFiles.addAll(list(f.assetIds()));
      if (q.control() == Control.FILE && q.preset() != null)
        for (Object value : map(q.preset().fields()).values())
          if (value instanceof List<?> values) values.forEach(v -> allFiles.add(v.toString()));
    }
    return new ArrayList<>(allFiles);
  }

  public Evaluation evaluate(Long id, EvaluateRequest request, String actor) {
    return evaluateInputs(id, request, actor, false);
  }

  public Evaluation evaluateTest(Long id, Map<String, Answer> answers) {
    return evaluateInputs(id, new EvaluateRequest(null, answers), null, true);
  }

  private Evaluation evaluateInputs(Long id, EvaluateRequest request, String actor, boolean test) {
    if (request == null) throw new IllegalArgumentException("프로세스 입력 정보가 필요합니다.");
    ProductMaster p = require(id);
    Process process =
        normalizeProcess(p, request.process() == null ? readProcess(p) : request.process());
    Map<String, Answer> answers = new LinkedHashMap<>(map(request.answers()));
    answers.putAll(fixedAnswers(p));
    Evaluation evaluated = ProductStudioEngine.evaluateWithDiagrams(process, answers);
    if (!test) assets.validateAnswers(process, evaluated.answers(), actor);
    return evaluated;
  }

  public ProductMaster publicProduct(String token) {
    ProductMaster p =
        products
            .findByQrPublicToken(token)
            .filter(
                x ->
                    x.getStatus() == ProductMasterStatus.ACTIVE
                        && x.getStudioDefinitionJson() != null)
            .orElseThrow(() -> new NoSuchElementException("공개된 제품을 찾을 수 없습니다."));
    orderCompanies.requirePublicAllowed(p.getId());
    if (variants(p).stream()
        .anyMatch(
            v -> {
              ProductAttributeGroup g = attributes.require(v.groupId());
              return !g.isActive()
                  || g.getValues().stream()
                      .anyMatch(x -> list(v.valueIds()).contains(x.getId()) && !x.isActive());
            })) throw new NoSuchElementException("현재 선택할 수 없는 제품입니다.");
    return p;
  }

  public PublicProduct previewSchema(Long id) {
    ProductMaster p = require(id);
    PublicProduct v = schemaOf(p);
    return new PublicProduct(
        v.productName(),
        v.catalogCode(),
        v.status(),
        allProductAssets(p),
        v.productAssetIds(),
        v.process(),
        v.productionHours(),
        v.unitPrice(),
        v.faqTopicId());
  }

  public PublicProduct publicSchema(String token) {
    return schemaOf(publicProduct(token));
  }

  private PublicProduct schemaOf(ProductMaster p) {
    String token = p.getQrPublicToken();
    Process process = normalizeProcess(p, readProcess(p));
    return new PublicProduct(
        p.getProductName(),
        p.getCatalogCode(),
        status(p),
        assets.publicViews(allProductAssets(p), token),
        assets.owned("PRODUCT", p.getId()).stream().map(AssetView::id).toList(),
        customerProcess(process),
        p.getProductionHours(),
        p.getUnitPrice(),
        p.getFaqTopicId());
  }

  private Process customerProcess(Process process) {
    List<Question> safe = new ArrayList<>();
    for (Question q : process.questions()) {
      GroupView g = attributes.view(attributes.require(q.groupId()));
      List<String> questionAssets = new ArrayList<>(list(q.assetIds()));
      questionAssets.addAll(ProductStudioMedia.questionAssets(g).stream()
          .map(AssetView::id).toList());
      List<Choice> choices = new ArrayList<>();
      for (Choice c : list(q.choices())) {
        List<String> ids = new ArrayList<>(list(c.assetIds()));
        g.values().stream()
            .filter(v -> v.key().equals(c.key()))
            .findFirst()
            .ifPresent(v -> ids.addAll(v.assets().stream().map(AssetView::id).toList()));
        choices.add(
            new Choice(
                c.key(), customer(c.labels()), null, ids.stream().distinct().toList(), c.guide(), c.helpDisplay(), c.numericValue(), c.excludes(), ProductOptionBadge.normalize(c.badge())));
      }
      safe.add(
          new Question(
              q.key(),
              q.groupId(),
              customer(q.labels()),
              q.control(),
              q.fixed(),
              q.visible(),
              q.required(),
              q.requireRule(),
              q.question(),
              q.guide(),
              choices,
              list(q.fields()).stream()
                  .map(
                      f ->
                          new Field(
                              f.key(),
                              customer(f.labels()),
                              null,
                              f.required(),
                              f.allowNegative(),
                              f.min(),
                              f.max(),
                              f.step(),
                              f.minLength(),
                              f.maxLength(),
                              f.format(),
                              f.unit(),
                              f.extensions(),
                              f.minFiles(),
                              f.maxFiles(),
                              f.maxFileMB(),
                              f.guide(),
                              f.bundleKey(),
                              list(f.assetIds()), f.helpDisplay(), f.placeholder(), f.useDefault()))
                  .toList(),
              questionAssets.stream().distinct().toList(),
              q.numberCases(),
              q.preset(), q.helpDisplay()));
    }
    return new Process(process.schemaVersion(), safe, List.of(),
        list(process.inputLimits()), list(process.notices()), process.confirmationMessage(), process.diagrams());
  }

  private Labels customer(Labels labels) {
    return new Labels(labels.customer(), labels.customer(), labels.customer());
  }

  /** Customer test keeps draft access while using the same customer projection as the public flow. */
  public Evaluation evaluateCustomerPreview(Long id, Map<String, Answer> submitted, String actor) {
    return customerEvaluation(evaluateCustomerInputs(require(id), submitted, actor, true));
  }

  public Evaluation evaluatePublic(String token, Map<String, Answer> submitted, String actor) {
    ProductMaster p = publicProduct(token);
    return customerEvaluation(evaluateCustomerInputs(p, submitted, actor, false));
  }

  /** Server verification for customer pricing and checkout; retains internal evaluation fields. */
  public Evaluation evaluateCustomerVerified(Long id, Map<String, Answer> submitted, String actor) {
    return evaluateCustomerInputs(require(id), submitted, actor, false);
  }

  private Evaluation evaluateCustomerInputs(ProductMaster product, Map<String, Answer> submitted,
      String actor, boolean preview) {
    Process process = null;
    String stage = "READ_PROCESS";
    Evaluation evaluated;
    Process normalized;
    try {
      process = readProcess(product);
      stage = "NORMALIZE_PROCESS";
      normalized = normalizeProcess(product, process);
      stage = "FIXED_ANSWERS";
      Map<String, Answer> answers = new LinkedHashMap<>(map(submitted));
      answers.putAll(fixedAnswers(product));
      stage = "EVALUATE_PROCESS";
      evaluated = ProductStudioEngine.evaluateWithDiagrams(normalized, answers);
    } catch (RuntimeException failure) {
      throw ProductStudioCustomerDiagnostics.failure(product, process, stage, preview, failure);
    }
    // Keep ordinary attachment validation messages and access checks unchanged.
    if (!preview) assets.validateAnswers(normalized, evaluated.answers(), actor);
    return evaluated;
  }

  /** Same accepted answers and saved engine as management, with a customer-only response. */
  public PriceQuote quotePublic(String token, Map<String, Answer> submitted, String actor) {
    ProductMaster p = publicProduct(token);
    Evaluation evaluated = evaluateCustomerInputs(p, submitted, actor, false);
    if (!evaluated.complete()) {
      List<String> errors = evaluated.questions().stream().filter(QuestionState::visible)
          .flatMap(state -> list(state.errors()).stream()).distinct().toList();
      return new PriceQuote(null, false, errors.isEmpty()
          ? List.of("필수 옵션과 입력값을 확인해 주세요.") : errors);
    }
    if (!p.isNonStandard()) return p.getUnitPrice() == null
        ? new PriceQuote(null, false, List.of("이 제품의 가격 정보가 아직 등록되지 않았습니다."))
        : new PriceQuote(p.getUnitPrice(), true, List.of());
    try {
      var result = pricing.getObject().evaluate(p.getId(),
          new com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.EvaluateRequest(null, evaluated.answers()));
      return result.complete() && result.total() != null
          ? new PriceQuote(result.total(), true, List.of())
          : new PriceQuote(null, false, List.of("선택한 구성의 가격을 계산하지 못했습니다. 옵션을 다시 확인하거나 제품 문의를 이용해 주세요."));
    } catch (IllegalArgumentException | IllegalStateException e) {
      // Do not publish administrator term names or private pricing diagnostics on public pages.
      return new PriceQuote(null, false, List.of("현재 제품 구성의 가격 정보를 확인 중입니다. 잠시 후 다시 시도하거나 제품 문의를 이용해 주세요."));
    }
  }

  private Evaluation customerEvaluation(Evaluation result) {
    Map<String, Question> safe =
        customerProcess(
                new Process(
                    2,
                    result.questions().stream().map(QuestionState::question).toList(),
                    List.of()))
            .questions()
            .stream()
            .collect(Collectors.toMap(Question::key, q -> q));
    return new Evaluation(
        result.questions().stream()
            .map(
                s ->
                    new QuestionState(
                        safe.get(s.question().key()),
                        s.visible(),
                        s.required(),
                        s.allowed(),
                        s.answer(),
                        s.errors(),
                        List.of(),
                        list(s.notices())))
            .toList(),
        result.answers(),
        List.of(),
        result.complete());
  }

  private List<AssetView> allProductAssets(ProductMaster p,List<GroupView> groups) {
    List<AssetView> files=new ArrayList<>(assets.owned("PRODUCT",p.getId()));
    files.addAll(assets.owned("PROCESS",p.getId()));
    Map<Long,Variant> byGroup=variants(p).stream().collect(Collectors.toMap(Variant::groupId,v -> v));
    for (GroupView group:groups) {
      files.addAll(group.assets());Variant v=byGroup.get(group.id());
      group.values().stream().filter(value -> list(v.valueIds()).contains(value.id())).forEach(value -> files.addAll(value.assets()));
      if (group.control()==Control.FILE) for (Object raw:map(v.inputs()).values())
        if (raw instanceof List<?> ids) for (Object id:ids) files.add(assets.view(assets.require(String.valueOf(id))));
    }
    return files.stream().collect(Collectors.toMap(AssetView::id,x -> x,(a,b) -> a,LinkedHashMap::new)).values().stream().toList();
  }

  public List<AssetView> allProductAssets(ProductMaster p) {
    List<AssetView> files = new ArrayList<>(assets.owned("PRODUCT", p.getId()));
    files.addAll(assets.owned("PROCESS", p.getId()));
    for (Variant v : variants(p)) {
      GroupView g = attributes.view(attributes.require(v.groupId()));
      files.addAll(g.assets());
      for (ValueView x : g.values())
        if (list(v.valueIds()).contains(x.id())) files.addAll(x.assets());
    }
    for (Variant v : variants(p))
      if (attributes.control(attributes.require(v.groupId())) == Control.FILE)
        for (Object value : map(v.inputs()).values())
          if (value instanceof List<?> ids)
            for (Object id : ids) files.add(assets.view(assets.require(String.valueOf(id))));
    return files.stream()
        .collect(Collectors.toMap(AssetView::id, x -> x, (a, b) -> a, LinkedHashMap::new))
        .values()
        .stream()
        .toList();
  }

  private void bindInputFiles(List<Variant> selected, String actor) {
    for (Variant v : selected) {
      ProductAttributeGroup g = attributes.require(v.groupId());
      if (!g.isNonStandard() && attributes.control(g) == Control.FILE)
        for (Field field : attributes.fieldsFor(g)) {
          Object raw = map(v.inputs()).get(field.key());
          if (raw == null) continue;
          if (!(raw instanceof List<?> ids))
            throw new IllegalArgumentException("고정 파일 입력을 확인해 주세요.");
          List<String> names = ids.stream().map(String::valueOf).toList();
          for (String id : names) {
            ProductStudioAsset a = assets.require(id);
            String name = a.getOriginalName();
            String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            if (!field.extensions().contains(ext)
                || a.getFileSize() > field.maxFileMB() * 1024L * 1024L)
              throw new IllegalArgumentException("고정 입력 파일의 형식 또는 용량을 확인해 주세요.");
          }
          assets.bindFixedInputs(names, actor);
        }
    }
  }

  public ProductStudioAsset publicAsset(String token, String id) {
    ProductMaster p = publicProduct(token);
    if (allProductAssets(p).stream().noneMatch(a -> a.id().equals(id)))
      throw new NoSuchElementException("이 제품의 첨부파일이 아닙니다.");
    return assets.require(id);
  }

  @Transactional
  public List<AssetView> attachAssets(String type, Long id, List<String> ids, String actor) {
    if (Set.of("PRODUCT", "PROCESS").contains(type)) products.findForUpdate(id).orElseThrow();
    validateAttachmentOwner(type, id);
    List<String> wanted = list(ids);
    if ("GROUP".equals(type)) {
      Set<String> retained = new LinkedHashSet<>(wanted);
      attributes.fieldsFor(attributes.require(id)).forEach(f -> retained.addAll(list(f.assetIds())));
      wanted = new ArrayList<>(retained);
    }
    assets.attach(type, id, wanted, actor);
    return assets.owned(type, id);
  }

  public void validateAttachmentOwner(String type, Long id) {
    switch (type) {
      case "PRODUCT" -> require(id);
      case "PROCESS" -> requireNoActuals(require(id));
      case "GROUP" -> {
        attributes.requireEditableGroup(id);
      }
      case "VALUE" -> {
        ProductAttributeValue v =
            values.findById(id).orElseThrow(() -> new NoSuchElementException("보기를 찾을 수 없습니다."));
        attributes.noActuals(v.getGroup().getId());
      }
      default -> throw new IllegalArgumentException("첨부 대상을 확인해 주세요.");
    }
  }

  public CatalogResult catalog(Map<Long, String> selections, int page) {
    return catalog(selections, page, null);
  }

  public CatalogResult catalog(Map<Long, String> selections, int page, Boolean custom) {
    if (map(selections).size() > MAX_QUESTIONS)
      throw new IllegalArgumentException("선택 조건이 너무 많습니다.");
    List<ProductMaster> candidates =
        products.findAll(
            (Specification<ProductMaster>)
                (r, q, b) ->
                    b.and(
                        b.equal(r.get("status"), ProductMasterStatus.ACTIVE),
                        b.isNotNull(r.get("studioDefinitionJson"))),
            Sort.by("id"));
    Set<Long> denied = orderCompanies.publicDeniedIds();
    candidates = candidates.stream().filter(p -> !denied.contains(p.getId())).toList();
    if (custom != null)
      candidates = candidates.stream().filter(p -> p.isNonStandard() == custom).toList();
    Map<Long, List<Variant>> byProduct = new LinkedHashMap<>();
    for (ProductMaster p : candidates) {
      List<Variant> selected = variants(p);
      boolean valid = true;
      for (Variant v : selected) {
        ProductAttributeGroup g = attributes.require(v.groupId());
        if (!g.isActive()
            || g.getValues().stream()
                .anyMatch(x -> list(v.valueIds()).contains(x.getId()) && !x.isActive())) {
          valid = false;
          break;
        }
      }
      for (var pick : map(selections).entrySet()) {
        Variant v =
            selected.stream()
                .filter(x -> x.groupId().equals(pick.getKey()))
                .findFirst()
                .orElse(null);
        if ("0".equals(pick.getValue())) {
          if (v != null) valid = false;
        } else if (text(pick.getValue()).startsWith("I:")) {
          if (v == null
              || !("I:" + codes.configurationHash(json.write(canonical(v.inputs()))))
                  .equals(pick.getValue())) valid = false;
        } else if (v == null
            || list(v.valueIds()).stream().noneMatch(id -> id.toString().equals(pick.getValue())))
          valid = false;
      }
      if (valid) byProduct.put(p.getId(), selected);
    }
    candidates = candidates.stream().filter(p -> byProduct.containsKey(p.getId())).toList();
    CatalogStep next = null;
    if (!candidates.isEmpty()) {
      Long nextGroup = null;
      for (Variant v : byProduct.get(candidates.get(0).getId()))
        if (attributes.asksQuestion(attributes.require(v.groupId()))
            && !map(selections).containsKey(v.groupId())
            && (!v.valueIds().isEmpty() || !map(v.inputs()).isEmpty())) {
          nextGroup = v.groupId();
          break;
        }
      if (nextGroup != null) {
        final Long groupId = nextGroup;
        ProductAttributeGroup g = attributes.require(groupId);
        GroupView gv = attributes.view(g);
        Set<Long> options = new LinkedHashSet<>();
        boolean absent = false;
        for (ProductMaster p : candidates) {
          Variant v =
              byProduct.get(p.getId()).stream()
                  .filter(x -> groupId.equals(x.groupId()))
                  .findFirst()
                  .orElse(null);
          if (v == null) absent = true;
          else options.addAll(v.valueIds());
        }
        String imageToken = candidates.get(0).getQrPublicToken();
        List<CatalogOption> items = new ArrayList<>();
        for (ValueView v : gv.values())
          if (options.contains(v.id())) {
            String token =
                candidates.stream()
                    .filter(
                        p ->
                            byProduct.get(p.getId()).stream()
                                .anyMatch(
                                    x ->
                                        groupId.equals(x.groupId())
                                            && x.valueIds().contains(v.id())))
                    .findFirst()
                    .orElseThrow()
                    .getQrPublicToken();
            items.add(
                new CatalogOption(
                    v.id().toString(),
                    v.labels().customer(),
                    assets.publicViews(v.assets(), token),
                    v.guide(), v.helpDisplay()));
          }
        if (!choice(gv.control())) {
          Set<String> inputKeys = new HashSet<>();
          for (ProductMaster p : candidates)
            for (Variant v : byProduct.get(p.getId()))
              if (v.groupId().equals(groupId)) {
                String key = "I:" + codes.configurationHash(json.write(canonical(v.inputs())));
                if (inputKeys.add(key))
                  items.add(
                      new CatalogOption(
                          key,
                          gv.fields().stream()
                              .filter(f -> map(v.inputs()).containsKey(f.key()))
                              .map(
                                  f ->
                                      f.labels().customer()
                                          + ": "
                                          + (gv.control() == Control.FILE
                                              ? "첨부파일 "
                                                  + ((List<?>) v.inputs().get(f.key())).size()
                                                  + "개"
                                              : display(v.inputs().get(f.key()))))
                              .collect(Collectors.joining(" / ")),
                          assets.publicViews(ProductStudioMedia.inputAssets(gv, v.inputs()),
                              p.getQrPublicToken()),
                          gv.fields().stream()
                              .filter(f -> map(v.inputs()).containsKey(f.key()))
                              .map(Field::guide)
                              .filter(x -> x != null && !x.isBlank())
                              .collect(Collectors.joining("\n"))));
              }
        }
        if (absent) items.add(new CatalogOption("0", "이 항목이 없는 제품", List.of()));
        next =
            new CatalogStep(
                groupId, g.getCustomerLabel(), items,
                assets.publicViews(ProductStudioMedia.questionAssets(gv), imageToken));
      }
    }
    int totalPages = (candidates.size() + 199) / 200,
        safePage = Math.max(0, Math.min(page, Math.max(0, totalPages - 1)));
    List<CatalogItem> result =
        next == null
            ? candidates.stream()
                .skip(safePage * 200L)
                .limit(200)
                .map(
                    p ->
                        new CatalogItem(
                            p.getProductName(),
                            p.getCatalogCode(),
                            p.getQrPublicToken(),
                            p.isNonStandard(),
                            status(p)))
                .toList()
            : List.of();
    return new CatalogResult(next, candidates.size(), result, safePage, totalPages);
  }
}
