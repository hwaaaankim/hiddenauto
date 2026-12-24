package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;

import com.dev.HiddenBATHAuto.enums.productmaster.*;
import com.dev.HiddenBATHAuto.model.productmaster.*;
import com.dev.HiddenBATHAuto.repository.productmaster.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductStudioAttributeService {
  private final com.dev.HiddenBATHAuto.repository.productmaster.ProductActualRepository actuals;

  @Transactional
  public void noActuals(Long groupId) {
    // Serialize shared group changes with registration of a concrete child product.
    products
        .findAll(
            (root, query, b) -> {
              query.distinct(true);
              return b.equal(root.join("components").get("group").get("id"), groupId);
            })
        .stream()
        .map(ProductMaster::getId)
        .sorted()
        .forEach(products::findForUpdate);
    if (!actuals.lockForGroup(groupId).isEmpty())
      throw new IllegalStateException("실 제품이 소속된 제품에서 사용하는 그룹·옵션은 수정하거나 삭제할 수 없습니다.");
  }

  public static final Set<String> BASE = Set.of("CATEGORY", "SUBCATEGORY", "SERIES");
  private final ProductMasterRepository products;
  private final ProductAttributeGroupRepository groups;
  private final ProductAttributeValueRepository values;
  private final ProductComponentRepository components;
  private final ProductStudioAssetService assets;
  private final ProductMasterCodeService codes;
  private final ProductStudioJson json;
  private final EntityManager entityManager;

  /** Shared custom definitions are immutable once used; product-local processes remain editable. */
  @Transactional
  public void requireEditableGroup(Long id) {
    ProductAttributeGroup group = require(id);
    if (group.isNonStandard()) {
      entityManager.lock(group, LockModeType.PESSIMISTIC_WRITE);
      entityManager.refresh(group);
      if (components.existsByGroupId(id))
        throw new IllegalStateException(
            "제품에서 사용하는 비규격 공통 그룹은 설정·이미지를 변경하거나 삭제할 수 없습니다. "
                + "질문·입력 필드·옵션·범위·분기·제품별 이미지는 해당 제품의 프로세스에서 수정해 주세요.");
    }
    noActuals(id);
  }

  @Transactional
  public List<GroupView> bootstrap(String actor) {
    List<ProductAttributeGroup> all = groups.findAllByOrderBySortOrderAscIdAsc();
    for (String role : List.of("CATEGORY", "SUBCATEGORY", "SERIES")) {
      List<ProductAttributeGroup> found =
          all.stream().filter(g -> g.getSystemRole().name().equals(role)).toList();
      if (found.size() > 1) throw new IllegalStateException("필수그룹 데이터가 중복되어 초기화할 수 없습니다: " + role);
      if (found.size() == 1) {
        ProductAttributeGroup g = found.get(0);
        if (!choice(control(g)) || control(g) != Control.RADIO || g.isNonStandard())
          throw new IllegalStateException(
              "기본그룹의 입력 방식을 규격 하나선택형으로 수정해 주세요: " + g.getManagementLabel());
        if (!role.equals(g.getBaseRole())) {
          g.setBaseRole(role);
          g.setUpdatedBy(actor);
        }
        if (!"SUBCATEGORY".equals(role) && !g.isAskQuestion()) {
          g.setAskQuestion(true);
          g.setUpdatedBy(actor);
        }
        continue;
      }
      String name = ProductAttributeRole.valueOf(role).getLabelKr();
      if (groups.existsByCustomerLabelIgnoreCase(name))
        throw new IllegalStateException("필수그룹과 같은 이름의 옵션그룹이 있습니다. 해당 옵션그룹의 이름을 변경해 주세요: " + name);
      saveGroupInternal(
          new GroupEdit(
              null,
              null,
              new Labels(name, name, name),
              role,
              Control.RADIO,
              false,
              true,
              true,
              name + "를 선택해 주세요.",
              "",
              List.of()),
          actor,
          true);
    }
    return catalog();
  }

  public List<GroupView> catalog() {
    return groups.findAllByOrderBySortOrderAscIdAsc().stream().map(this::view).toList();
  }

  /** Customer reads include only used groups plus the three base classification groups. */
  public List<GroupView> customerCatalog(Collection<Long> groupIds) {
    var selected = groups.findForCustomer(groupIds.isEmpty()?List.of(-1L):groupIds,
        List.of(ProductAttributeRole.CATEGORY,ProductAttributeRole.SUBCATEGORY,ProductAttributeRole.SERIES));
    Map<Long,List<AssetView>> groupFiles=assets.ownedBatch("GROUP",selected.stream().map(ProductAttributeGroup::getId).toList());
    Map<Long,List<AssetView>> valueFiles=assets.ownedBatch("VALUE",selected.stream().flatMap(g -> g.getValues().stream()).map(ProductAttributeValue::getId).toList());
    List<Long> custom=selected.stream().filter(ProductAttributeGroup::isNonStandard).map(ProductAttributeGroup::getId).toList();
    Set<Long> locked=custom.isEmpty()?Set.of():new HashSet<>(components.findUsedGroupIds(custom));
    return selected.stream().map(g -> view(g,groupFiles.getOrDefault(g.getId(),List.of()),valueFiles,locked.contains(g.getId()))).toList();
  }

  public ProductAttributeGroup require(Long id) {
    return groups.findById(id).orElseThrow(() -> new NoSuchElementException("그룹을 찾을 수 없습니다."));
  }

  private String helpDisplay(String mode) {
    if (mode == null || mode.isBlank()) return "ALWAYS";
    if (!Set.of("ALWAYS", "ICON").contains(mode)) throw new IllegalArgumentException("안내 표시 방식은 항시 표시 또는 아이콘으로 선택해 주세요.");
    return mode;
  }

  public Control control(ProductAttributeGroup g) {
    return Control.valueOf(g.getStudioControl());
  }

  public boolean asksQuestion(ProductAttributeGroup g) {
    if (g.getSystemRole() == ProductAttributeRole.SUBCATEGORY) return false;
    return g.getSystemRole() == ProductAttributeRole.CATEGORY
        || g.getSystemRole() == ProductAttributeRole.SERIES
        || g.isAskQuestion();
  }

  public List<Field> fieldsFor(ProductAttributeGroup g) {
    return json.list(g.getStudioFieldsJson(), Field.class);
  }

  public Labels labelsOf(ProductAttributeGroup g) {
    return customerLabels(new Labels(g.getCustomerLabel(), null, null));
  }

  public Labels labelsOf(ProductAttributeValue v) {
    return new Labels(v.getCustomerLabel(), v.getProductionLabel(), v.getManagementLabel());
  }

  public String namePart(ProductAttributeValue v) {
    return v.getNamePart() == null ? v.getCustomerLabel() : v.getNamePart();
  }

  public GroupView view(ProductAttributeGroup g) {
    return view(g,assets.owned("GROUP",g.getId()),null,g.isNonStandard() && components.existsByGroupId(g.getId()));
  }

  private GroupView view(ProductAttributeGroup g,List<AssetView> groupAssets,
      Map<Long,List<AssetView>> valueFiles,boolean locked) {
    List<ValueView> options =
        g.getValues().stream()
            .sorted(
                Comparator.comparingInt(ProductAttributeValue::getSortOrder)
                    .thenComparing(ProductAttributeValue::getId))
            .map(v -> valueFiles==null?view(v):view(v,valueFiles.getOrDefault(v.getId(),List.of())))
            .toList();
    return new GroupView(
        g.getId(),
        g.getRowVersion(),
        g.getGroupCode(),
        labelsOf(g),
        g.getSystemRole().name(),
        control(g),
        g.isNonStandard(),
        g.isIncludeInName(),
        g.isActive(),
        g.getQuestionText(),
        g.getCustomerGuide(),
        fieldsFor(g),
        options,
        groupAssets,
        asksQuestion(g),
        g.getSystemRole() != ProductAttributeRole.SUBCATEGORY && g.isPriceImpact(),
        locked, g.getHelpDisplay(), g.isDiagramResponse());
  }

  public ValueView view(ProductAttributeValue v) {
    return view(v,assets.owned("VALUE",v.getId()));
  }

  private ValueView view(ProductAttributeValue v,List<AssetView> files) {
    return new ValueView(
        v.getId(),
        v.getRowVersion(),
        v.getValueCode(),
        labelsOf(v),
        namePart(v),
        v.isActive(),
        files,
        v.getAnswerGuide(), v.getHelpDisplay(), json.list(v.getExcludedChoicesJson(), String.class), ProductOptionBadge.read(v.getOptionBadgeJson(), json));
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public GroupView saveGroup(GroupEdit request, String actor) {
    return saveGroupInternal(request, actor, false);
  }

  private GroupView saveGroupInternal(GroupEdit request, String actor, boolean initializeBase) {
    if (request == null) throw new IllegalArgumentException("그룹 정보가 필요합니다.");
    Map<String, String> errors = new LinkedHashMap<>();
    Labels l = customerLabels(request.labels());
    if (l.customer().isBlank()) errors.put("labels.customer", "그룹 이름을 입력해 주세요.");
    else if (l.customer().length() > 80)
      errors.put("labels.customer", "그룹 이름은 80자 이하로 입력해 주세요.");
    if (!errors.isEmpty()) throw new ProductStudioValidationException(errors);
    try {
      fields(request.control(), request.fields(), request.nonStandard());
    } catch (IllegalArgumentException e) {
      throw new ProductStudioValidationException(Map.of("fields", e.getMessage()));
    }
    ProductAttributeGroup current = request.id() == null ? null : require(request.id());
    if (current != null) requireEditableGroup(current.getId());
    Set<String> previousFieldAssets = new HashSet<>();
    if (current != null)
      fieldsFor(current).forEach(f -> previousFieldAssets.addAll(list(f.assetIds())));
    // Classification is determined by the stored base group, never by an editor selection.
    ProductAttributeRole role =
        initializeBase
            ? ProductAttributeRole.valueOf(request.role())
            : current != null && BASE.contains(current.getSystemRole().name())
                ? current.getSystemRole()
                : ProductAttributeRole.GENERAL;
    boolean base = BASE.contains(role.name());
    if (base && (request.nonStandard() || request.control() != Control.RADIO || !request.active()))
      throw new IllegalArgumentException("대분류·중분류·시리즈는 활성화된 규격 하나선택형 기본그룹이어야 합니다.");
    if (base
        && (request.id() == null
            ? groups.existsBySystemRole(role)
            : groups.existsBySystemRoleAndIdNot(role, request.id())))
      throw new IllegalStateException("기본 역할 그룹은 하나만 만들 수 있습니다.");
    if (text(request.question()).length() > 300 || text(request.guide()).length() > 1000)
      throw new IllegalArgumentException("질문 또는 도움말이 너무 깁니다.");
    ProductAttributeGroup g =
        request.id() == null ? new ProductAttributeGroup() : require(request.id());
    if (request.id() != null) {
      version(request.version(), g.getRowVersion());
      if (BASE.contains(g.getSystemRole().name())
          && !g.getSystemRole().equals(role)
          && groups.findAllByOrderBySortOrderAscIdAsc().stream()
                  .filter(x -> x.getSystemRole() == g.getSystemRole())
                  .count()
              == 1) throw new IllegalArgumentException("유일한 기본그룹의 역할은 해제할 수 없습니다.");
      if ((components.existsByGroupId(g.getId()) || components.orderQuestionCount(g.getId())>0)
          && (control(g) != request.control()
              || g.isNonStandard() != request.nonStandard()
              || (BASE.contains(g.getSystemRole().name()) && g.getSystemRole() != role)
              || !ProductStudioMedia.sameFieldStructure(fieldsFor(g), request.fields())))
        throw new IllegalStateException(
            "제품이 사용하는 그룹의 유형·역할·입력 필드 정의는 변경할 수 없습니다. 규격 입력 필드의 안내 이미지·파일만 변경할 수 있으며, 제품별 비규격 필드는 비규격 제품에서 편집해 주세요.");
      if (!g.getValues().isEmpty() && (!choice(request.control()) || request.nonStandard()))
        throw new IllegalArgumentException("보기가 등록된 그룹을 입력형 또는 비규격으로 바꿀 수 없습니다.");
    }
    boolean duplicate =
        request.id() == null
            ? groups.existsByCustomerLabelIgnoreCase(l.customer().trim())
                || groups.existsByProductionLabelIgnoreCase(l.production().trim())
                || groups.existsByManagementLabelIgnoreCase(l.management().trim())
            : groups.existsByCustomerLabelIgnoreCaseAndIdNot(l.customer().trim(), g.getId())
                || groups.existsByProductionLabelIgnoreCaseAndIdNot(
                    l.production().trim(), g.getId())
                || groups.existsByManagementLabelIgnoreCaseAndIdNot(
                    l.management().trim(), g.getId());
    if (duplicate) {
      errors.put("labels.customer", "기존 그룹의 이름과 중복됩니다. 다른 그룹 이름을 입력해 주세요.");
      throw new ProductStudioValidationException(errors);
    }
    if (request.id() == null) {
      g.setGroupCode(codes.newGroupCode());
      g.setCreatedBy(actor);
      g.setSortOrder(groups.findMaxSortOrder() + 10);
    }
    g.setCustomerLabel(l.customer().trim());
    g.setProductionLabel(l.production().trim());
    g.setManagementLabel(l.management().trim());
    g.setSystemRole(role);
    g.setBaseRole(base ? role.name() : null);
    g.setStudioControl(request.control().name());
    g.setNonStandard(request.nonStandard());
    boolean ask =
        role == ProductAttributeRole.CATEGORY || role == ProductAttributeRole.SERIES
            ? true
            : request.askQuestion() == null
            ? role != ProductAttributeRole.SUBCATEGORY
            : request.askQuestion();
    boolean questionModeChanged = request.id() != null && g.isAskQuestion() != ask;
    g.setAskQuestion(role != ProductAttributeRole.SUBCATEGORY && ask);
    if (request.priceImpact() && !request.nonStandard())
      throw new IllegalArgumentException("제품 단가 영향은 비규격 그룹에서만 설정할 수 있습니다.");
    if (request.diagramResponse() && (!request.nonStandard() || !request.priceImpact() || request.control() != Control.NUMBER || !ask))
      throw new IllegalArgumentException("웹다이어그램 응답은 고객 질문인 가격영향 비규격 숫자입력 그룹에서만 사용합니다.");
    g.setDiagramResponse(request.diagramResponse());
    g.setPriceImpact(role != ProductAttributeRole.SUBCATEGORY && request.priceImpact());
    g.setIncludeInName(request.includeInName() && (request.nonStandard() || choice(request.control())));
    g.setStudioFieldsJson(json.write(request.nonStandard() ? List.of() : list(request.fields())));
    g.setQuestionText(text(request.question()));
    g.setCustomerGuide(text(request.guide()));
    g.setHelpDisplay(helpDisplay(request.helpDisplay()));
    g.setActive(request.active());
    g.setUpdatedBy(actor);
    g.setUpdatedAt(LocalDateTime.now());
    groups.saveAndFlush(g);
    // Field illustrations use the shared group's ownership and are retained separately from its
    // general attachments. Removing a field removes its otherwise unreferenced illustrations.
    Set<String> wantedAssets = new LinkedHashSet<>();
    for (AssetView a : assets.owned("GROUP", g.getId()))
      if (!previousFieldAssets.contains(a.id())) wantedAssets.add(a.id());
    fieldsFor(g).forEach(f -> wantedAssets.addAll(list(f.assetIds())));
    assets.attach("GROUP", g.getId(), new ArrayList<>(wantedAssets), actor);
    if (questionModeChanged) {
      for (ProductMaster p :
          products.findAll(
              (root, query, builder) -> {
                query.distinct(true);
                return builder.and(
                    builder.equal(root.join("components").get("group").get("id"), g.getId()),
                    builder.isTrue(root.get("nonStandard")));
              }))
        if (p.getStatus() != ProductMasterStatus.DISCONTINUED) {
          p.setStatus(ProductMasterStatus.DRAFT);
          p.setUpdatedBy(actor);
        }
    }
    return view(g);
  }

  @Transactional
  public List<ValueView> saveValues(Long groupId, List<ValueEdit> requests, String actor) {
    ProductAttributeGroup g = require(groupId);
    if (g.getSystemRole() == ProductAttributeRole.SUBCATEGORY)
      throw new IllegalArgumentException("중분류는 개발자 관리 속성입니다. 일반 화면에서 옵션을 추가·수정할 수 없습니다.");
    noActuals(groupId);
    if (!choice(control(g)) || g.isNonStandard())
      throw new IllegalArgumentException("비규격 보기는 해당 제품의 프로세스에서 등록해 주세요. 입력형에는 보기를 등록할 수 없습니다.");
    if (requests == null || requests.isEmpty() || requests.size() > 200)
      throw new IllegalArgumentException("보기는 한 번에 1~200개까지 등록합니다.");
    Map<String, String> inputErrors = new LinkedHashMap<>();
    Set<Long> editedIds =
        requests.stream()
            .filter(java.util.Objects::nonNull)
            .map(ValueEdit::id)
            .filter(java.util.Objects::nonNull)
            .collect(java.util.stream.Collectors.toSet());
    for (int i = 0; i < requests.size(); i++) {
      ValueEdit item = requests.get(i);
      if (item == null) {
        inputErrors.put(String.valueOf(i), "빈 보기입니다.");
        continue;
      }
      checkLabels(item.labels(), i + ".", 120, inputErrors);
      try { ProductOptionBadge.normalize(item.badge()); }
      catch (IllegalArgumentException bad) { inputErrors.put(i + ".badge.text", bad.getMessage()); }
      if (text(item.namePart()).length() > 160)
        inputErrors.put(i + ".namePart", "제품명 구성 문자는 160자 이하입니다.");
      if (item.labels() != null) {
        for (int j = 0; j < i; j++)
          if (requests.get(j) != null && requests.get(j).labels() != null) {
            duplicateLabels(
                item.labels(),
                requests.get(j).labels(),
                i + ".",
                inputErrors,
                "같은 그룹의 보기 표시명이 중복됩니다. (" + (j + 1) + "번째 보기)");
            duplicateLabels(
                requests.get(j).labels(),
                item.labels(),
                j + ".",
                inputErrors,
                "같은 그룹의 보기 표시명이 중복됩니다. (" + (i + 1) + "번째 보기)");
          }
        for (var existing : g.getValues())
          if (!editedIds.contains(existing.getId()))
            duplicateLabels(
                item.labels(), labelsOf(existing), i + ".", inputErrors, "같은 그룹의 보기 표시명이 중복됩니다.");
      }
    }
    if (!inputErrors.isEmpty()) throw new ProductStudioValidationException(inputErrors);
    Set<Long> requestedIds = new HashSet<>();
    List<Labels> pendingLabels = new ArrayList<>();
    for (ValueEdit item : requests) {
      if (item == null) throw new IllegalArgumentException("빈 보기입니다.");
      labels(item.labels(), 120);
      if (item.id() != null && !requestedIds.add(item.id()))
        throw new IllegalArgumentException("보기 ID가 중복됩니다.");
      pendingLabels.add(item.labels());
    }
    for (ProductAttributeValue existing : g.getValues()) {
      if (!requestedIds.contains(existing.getId()))
        pendingLabels.add(
            new Labels(
                existing.getCustomerLabel(),
                existing.getProductionLabel(),
                existing.getManagementLabel()));
    }
    uniqueLabels(pendingLabels, "같은 그룹의 보기");
    Set<Long> ids = new HashSet<>();
    List<ValueView> result = new ArrayList<>();
    int order = values.findMaxSortOrderByGroupId(groupId);
    for (ValueEdit request : requests) {
      if (request == null) throw new IllegalArgumentException("빈 보기입니다.");
      labels(request.labels(), 120);
      if (text(request.namePart()).length() > 160)
        throw new IllegalArgumentException("제품명 구성 문자는 최대 160자입니다.");
      ProductAttributeValue v =
          request.id() == null
              ? new ProductAttributeValue()
              : values
                  .findWithGroupById(request.id())
                  .orElseThrow(() -> new NoSuchElementException("보기가 없습니다."));
      if (request.id() != null) {
        if (!ids.add(request.id()) || !v.getGroup().getId().equals(groupId))
          throw new IllegalArgumentException("보기 ID가 중복되었거나 다른 그룹의 보기입니다.");
        version(request.version(), v.getRowVersion());
      }
      Labels l =
          new Labels(
              normalizedLabel(request.labels().customer()),
              normalizedLabel(request.labels().production()),
              normalizedLabel(request.labels().management()));
      boolean duplicate =
          request.id() == null
              ? values.existsByGroupIdAndCustomerLabelIgnoreCase(groupId, l.customer().trim())
                  || values.existsByGroupIdAndProductionLabelIgnoreCase(
                      groupId, l.production().trim())
                  || values.existsByGroupIdAndManagementLabelIgnoreCase(
                      groupId, l.management().trim())
              : values.existsByGroupIdAndCustomerLabelIgnoreCaseAndIdNot(
                      groupId, l.customer().trim(), v.getId())
                  || values.existsByGroupIdAndProductionLabelIgnoreCaseAndIdNot(
                      groupId, l.production().trim(), v.getId())
                  || values.existsByGroupIdAndManagementLabelIgnoreCaseAndIdNot(
                      groupId, l.management().trim(), v.getId());
      if (duplicate) throw new IllegalStateException("같은 그룹에 동일한 표시명의 보기가 있습니다: " + l.customer());
      if (request.id() == null) {
        v.setGroup(g);
        v.setValueCode(codes.newValueCode());
        v.setCreatedBy(actor);
        v.setSortOrder(order += 10);
      }
      v.setCustomerLabel(l.customer().trim());
      v.setProductionLabel(l.production().trim());
      v.setManagementLabel(l.management().trim());
      v.setNamePart(request.namePart() == null ? l.customer() : request.namePart());
      if (text(request.guide()).length() > 2000)
        throw new IllegalArgumentException("안내메시지는 2,000자 이하입니다.");
      if (request.excludes() != null) {
        Set<String> allowedKeys = g.getValues().stream().map(ProductAttributeValue::getValueCode).collect(java.util.stream.Collectors.toSet());
        if (!request.excludes().isEmpty() && (control(g) != Control.CHECKBOX ||
            !allowedKeys.containsAll(request.excludes()) || request.excludes().contains(v.getValueCode())))
          throw new IllegalArgumentException("동시 선택 제한은 같은 그룹의 다른 보기를 선택해 주세요.");
        if (v.getId() != null && !request.excludes().isEmpty()) {
          var conflicts = components.conflictingProducts(v.getId(),request.excludes());
          if (!conflicts.isEmpty()) throw new IllegalArgumentException("함께 선택된 규격제품을 먼저 수정해 주세요. 제품 ID " + conflicts);
        }
        v.setExcludedChoicesJson(json.write(request.excludes().stream().distinct().toList()));
      }
      v.setOptionBadgeJson(json.write(ProductOptionBadge.normalize(request.badge())));
      v.setAnswerGuide(text(request.guide()));
      v.setHelpDisplay(helpDisplay(request.helpDisplay()));
      v.setActive(request.active());
      v.setUpdatedBy(actor);
      v.setUpdatedAt(LocalDateTime.now());
      if (request.id() == null) g.addValue(v);
      values.saveAndFlush(v);
      result.add(view(v));
    }
    return result;
  }

  @Transactional
  public void deleteGroup(Long id, String actor) {
    ProductAttributeGroup g = require(id);
    requireEditableGroup(id);
    if (BASE.contains(g.getSystemRole().name()))
      throw new IllegalArgumentException("기본그룹은 삭제할 수 없습니다.");
    if (components.existsByGroupId(id) || components.orderQuestionCount(id)>0)
      throw new IllegalStateException("제품에서 사용하는 그룹은 삭제할 수 없습니다. 비활성화를 사용해 주세요.");
    for (ProductAttributeValue value : new ArrayList<>(g.getValues()))
      assets.attach("VALUE", value.getId(), List.of(), actor);
    assets.attach("GROUP", id, List.of(), actor);
    groups.delete(g);
    groups.flush();
  }

  @Transactional
  public void deleteValue(Long id, String actor) {
    deleteValue(id, actor, false);
  }

  @Transactional
  public void deleteValue(Long id, String actor, boolean categoryManagement) {
    ProductAttributeValue value =
        values
            .findWithGroupById(id)
            .orElseThrow(() -> new NoSuchElementException("보기를 찾을 수 없습니다."));
    if ((value.getGroup().getSystemRole() == ProductAttributeRole.SUBCATEGORY) != categoryManagement)
      throw new IllegalArgumentException("해당 분류의 관리 화면에서 삭제해 주세요.");
    if (components.existsByValueId(id))
      throw new IllegalStateException("제품에서 사용하는 보기는 삭제할 수 없습니다. 비활성화를 사용해 주세요.");
    assets.attach("VALUE", id, List.of(), actor);
    value.getGroup().removeValue(value);
    values.delete(value);
    values.flush();
  }

  @Transactional
  public List<GroupView> reorderGroups(List<Long> ids, String actor) {
    List<ProductAttributeGroup> all = groups.findAllByOrderBySortOrderAscIdAsc();
    validateOrder(ids, all.stream().map(ProductAttributeGroup::getId).toList());
    for (int i = 0; i < ids.size(); i++) {
      ProductAttributeGroup g = require(ids.get(i));
      g.setSortOrder(i * 10);
      g.setUpdatedBy(actor);
    }
    groups.flush();
    return catalog();
  }

  @Transactional
  public GroupView reorderValues(Long id, List<Long> ids, String actor) {
    ProductAttributeGroup group = require(id);
    noActuals(id);
    validateOrder(ids, group.getValues().stream().map(ProductAttributeValue::getId).toList());
    for (int i = 0; i < ids.size(); i++) {
      ProductAttributeValue v = values.findById(ids.get(i)).orElseThrow();
      v.setSortOrder(i * 10);
      v.setUpdatedBy(actor);
    }
    values.flush();
    return view(group);
  }

  private void validateOrder(List<Long> ids, List<Long> expected) {
    if (ids == null
        || ids.size() != expected.size()
        || new HashSet<>(ids).size() != ids.size()
        || !new HashSet<>(ids).equals(new HashSet<>(expected)))
      throw new IllegalArgumentException("순서에 모든 항목을 한 번씩 포함해야 합니다. 목록을 새로고침해 주세요.");
  }

  public static void version(Long requested, long actual) {
    if (requested == null || requested != actual)
      throw new IllegalStateException("다른 사용자가 변경했거나 저장 버전이 없습니다. 새로고침 후 다시 시도해 주세요.");
  }

  private static void checkLabels(
      Labels labels, String prefix, int max, Map<String, String> errors) {
    String[] keys = {"customer", "production", "management"}, names = {"고객용", "생산팀용", "관리팀용"};
    String[] values =
        labels == null
            ? new String[] {"", "", ""}
            : new String[] {
              text(labels.customer()), text(labels.production()), text(labels.management())
            };
    for (int i = 0; i < 3; i++)
      if (values[i].isBlank() || values[i].length() > max)
        errors.put(prefix + "labels." + keys[i], names[i] + " 표시명은 1~" + max + "자로 입력해 주세요.");
  }

  private static void duplicateLabels(
      Labels a, Labels b, String prefix, Map<String, String> errors, String message) {
    String[] keys = {"customer", "production", "management"}, names = {"고객용", "생산팀용", "관리팀용"};
    String[] left = {a.customer(), a.production(), a.management()},
        right = {b.customer(), b.production(), b.management()};
    for (int i = 0; i < 3; i++)
      if (!normalizedLabel(left[i]).isBlank()
          && normalizedLabel(left[i]).equalsIgnoreCase(normalizedLabel(right[i])))
        errors.put(prefix + "labels." + keys[i], names[i] + " 표시명이 중복됩니다. " + message);
  }
}
