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
    lockOptionProducts(groupId);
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
    if (group.isNonStandard() && components.existsByGroupId(id))
      throw new IllegalStateException("사용 중인 비규격 공통 그룹은 변경할 수 없습니다.");
    lockOptionProducts(id);
    entityManager.lock(group, LockModeType.PESSIMISTIC_WRITE);
    if (group.isNonStandard() && components.existsByGroupId(id))
      throw new IllegalStateException("사용 중인 비규격 공통 그룹은 변경할 수 없습니다.");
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
    return views(groups.findAllByOrderBySortOrderAscIdAsc());
  }

  /** Customer reads include only used groups plus the three base classification groups. */
  public List<GroupView> customerCatalog(Collection<Long> groupIds) {
    var selected = groups.findForCustomer(groupIds.isEmpty()?List.of(-1L):groupIds,
        List.of(ProductAttributeRole.CATEGORY,ProductAttributeRole.SUBCATEGORY,ProductAttributeRole.SERIES));
    return views(selected);
  }

  private List<GroupView> views(List<ProductAttributeGroup> selected) {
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
    return views(List.of(g)).get(0);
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

  public record GroupBatch(GroupEdit group, FileChange files, OptionBatch options) {}

  // The editor commits the definition, field files, common files and option rows together.
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public GroupView saveEditor(GroupBatch batch, String actor) {
    if (batch == null || batch.group() == null) throw new IllegalArgumentException("그룹 정보가 필요합니다.");
    GroupView saved = saveGroupInternal(batch.group(), actor, false, batch.files());
    if (batch.options() != null) {
      OptionBatch options = batch.options();
      if (options.version() != null && !Objects.equals(options.version(), batch.group().version()))
        throw new IllegalStateException("그룹 버전이 다릅니다. 새로고침 후 확인해 주세요.");
      try {
        saveBatch(saved.id(), options, actor);
      } catch (ProductStudioValidationException ex) {
        Map<String,String> errors = new LinkedHashMap<>();
        ex.getFieldErrors().forEach((key,msg) -> errors.put("values." + key,msg));
        throw new ProductStudioValidationException(errors);
      }
      return view(require(saved.id()));
    }
    return saved;
  }

  private GroupView saveGroupInternal(GroupEdit request, String actor, boolean initializeBase) {
    return saveGroupInternal(request, actor, initializeBase, null);
  }

  private GroupView saveGroupInternal(GroupEdit request, String actor, boolean initializeBase, FileChange common) {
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
    var owned = assets.owned("GROUP", g.getId());
    for (AssetView a : owned)
      if (!previousFieldAssets.contains(a.id())) wantedAssets.add(a.id());
    if (common != null) {
      checkFiles(common, wantedAssets);
      wantedAssets.clear();
      wantedAssets.addAll(common.after());
    }
    fieldsFor(g).forEach(f -> wantedAssets.addAll(list(f.assetIds())));
    if (!sameFiles(owned.stream().map(AssetView::id).toList(), wantedAssets))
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
    return saveValuesInternal(groupId, requests, actor, null, false, Set.of());
  }

  // A missing change preserves attachments. An explicit empty list removes them.
  public record FileChange(List<String> before, List<String> after) {}
  private static final int MAX_OPTIONS = 5000;

  // With order present, rows contains only edits and additions. Files use absolute
  // indices in order. Null IDs consume new entries from rows in their submitted order.
  public record OptionBatch(List<ValueEdit> rows, Map<Integer, FileChange> files, Long version,
      List<Revision> order) {
    public OptionBatch(List<ValueEdit> rows, Map<Integer, FileChange> files, Long version) {
      this(rows, files, version, null);
    }
    public OptionBatch(List<ValueEdit> rows, Map<Integer, FileChange> files) { this(rows, files, null); }
  }

  private static boolean sameFiles(Collection<String> a, Collection<String> b) {
    return a.size() == b.size() && new HashSet<>(a).equals(new HashSet<>(b));
  }

  private static void checkFiles(FileChange change, Collection<String> current) {
    if (change.before() == null || change.after() == null || !sameFiles(current, change.before()))
      throw new IllegalStateException("첨부파일이 변경되었습니다. 새로고침 후 확인해 주세요.");
    if (change.after().size() > 200 || change.after().stream().anyMatch(Objects::isNull)
        || new HashSet<>(change.after()).size() != change.after().size())
      throw new IllegalArgumentException("첨부파일 중복 또는 개수 제한을 확인해 주세요.");
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public List<ValueView> saveOptionBatch(Long groupId, OptionBatch batch, String actor) {
    if (batch == null) throw new IllegalArgumentException("저장할 옵션이 없습니다.");
    requireEditableGroup(groupId);
    if (batch.version() != null) version(batch.version(), require(groupId).getRowVersion());
    return saveBatch(groupId, batch, actor);
  }

  private List<ValueView> saveBatch(Long groupId, OptionBatch batch, String actor) {
    var files = validateFiles(batch);
    if (batch.order() == null)
      return saveValuesInternal(groupId, batch.rows(), actor, files, true, Set.of());
    var existing = new HashMap<Long,ProductAttributeValue>();
    for (var v : require(groupId).getValues()) existing.put(v.getId(),v);
    var edits = new HashMap<Long,ValueEdit>();
    var additions = new ArrayDeque<ValueEdit>();
    for (var row : batch.rows()) {
      if (row == null) throw new IllegalArgumentException("빈 보기입니다.");
      if (row.id() == null) additions.add(row);
      else if (edits.put(row.id(),row) != null) throw new IllegalArgumentException("중복 수정 요청입니다.");
    }
    var all = new ArrayList<ValueEdit>(batch.order().size());
    var unchanged = new HashSet<Long>();
    for (var slot : batch.order()) {
      if (slot == null) throw new IllegalArgumentException("옵션 순서가 비어 있습니다.");
      if (slot.id() == null) {
        if (slot.version()!=null || additions.isEmpty()) throw new IllegalArgumentException("새 보기 순서를 확인해 주세요.");
        all.add(additions.remove());
        continue;
      }
      var v = existing.remove(slot.id());
      if (v == null) throw new IllegalStateException("보기 목록이 달라졌습니다. 새로고침해 주세요.");
      version(slot.version(), v.getRowVersion());
      var edit = edits.remove(slot.id());
      if (edit == null) {
        unchanged.add(v.getId());
        // Only the labels participate in validation. No other field is rewritten.
        edit = new ValueEdit(v.getId(), v.getRowVersion(), labelsOf(v), null, v.isActive());
      }
      all.add(edit);
    }
    if (!existing.isEmpty() || !edits.isEmpty() || !additions.isEmpty())
      throw new IllegalStateException("보기 목록에 누락된 항목이 있습니다. 새로고침해 주세요.");
    return saveValuesInternal(groupId, all, actor, files, true, unchanged);
  }

  private Map<Integer, FileChange> validateFiles(OptionBatch batch) {
    if (batch.rows() == null) throw new IllegalArgumentException("보기 목록이 없습니다.");
    int size = batch.order() == null ? batch.rows().size() : batch.order().size();
    if (size < 1 || size > MAX_OPTIONS || batch.rows().size() > size)
      throw new IllegalArgumentException("보기는 한 번에 1~5,000개까지 등록합니다.");
    Map<Integer, FileChange> changes = batch.files() == null ? Map.of() : batch.files();
    changes.forEach((i, change) -> {
      if (i == null || i < 0 || i >= size || change == null ||
          change.before() == null || change.after() == null)
        throw new IllegalArgumentException("옵션 첨부파일 변경 목록을 확인해 주세요.");
    });
    return changes;
  }

  private void lockOptionProducts(Long groupId) {
    // Keep the original product-before-actual lock order. Lock primary keys in bounded batches.
    var ids = entityManager.createQuery(
        "select distinct p.id from ProductMaster p join p.components c where c.group.id = :gid order by p.id",
        Long.class).setParameter("gid", groupId).getResultList();
    for (int i = 0; i < ids.size(); i += 250) {
      var page = ids.subList(i, Math.min(i + 250, ids.size()));
      // Avoid hydrating full product definitions and price JSON just to hold the same row locks.
      var locked = entityManager.createNativeQuery(
          "select id from tb_pm_product where id in (:ids) order by id for update")
          .setParameter("ids", page).getResultList();
      if (locked.size() != page.size())
        throw new IllegalStateException("연결 제품이 변경되었습니다. 새로고침 후 다시 확인해 주세요.");
    }
    if (!actuals.lockForGroup(groupId).isEmpty())
      throw new IllegalStateException("실 제품이 소속된 제품에서 사용하는 그룹·옵션은 수정하거나 삭제할 수 없습니다.");
  }

  private List<ValueView> saveValuesInternal(Long groupId, List<ValueEdit> requests, String actor,
      Map<Integer, FileChange> changes, boolean locked, Set<Long> unchanged) {
    boolean batch = changes != null;
    if (!locked) requireEditableGroup(groupId);
    ProductAttributeGroup g = require(groupId);
    if (g.getSystemRole() == ProductAttributeRole.SUBCATEGORY)
      throw new IllegalArgumentException("중분류는 개발자 관리 속성입니다. 일반 화면에서 옵션을 추가·수정할 수 없습니다.");
    if (!choice(control(g)) || g.isNonStandard())
      throw new IllegalArgumentException("비규격 보기는 해당 제품의 프로세스에서 등록해 주세요. 입력형에는 보기를 등록할 수 없습니다.");
    if (requests == null || requests.isEmpty() || requests.size() > MAX_OPTIONS)
      throw new IllegalArgumentException("보기는 한 번에 1~5,000개까지 등록합니다.");
    Map<String, String> inputErrors = new LinkedHashMap<>();
    Map<String,Integer> seen = new HashMap<>();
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
        String[] names = {item.labels().customer(),item.labels().production(),item.labels().management()};
        for (int k=0; k<names.length; k++) {
          String key = k + ":" + normalizedLabel(names[k]).toLowerCase(Locale.ROOT);
          Integer j = seen.putIfAbsent(key, i);
          if (j != null) {
            duplicateLabels(item.labels(), requests.get(j).labels(), i + ".", inputErrors,
                "같은 그룹의 보기 표시명이 중복됩니다. (" + (j + 1) + "번째 보기)");
            duplicateLabels(requests.get(j).labels(), item.labels(), j + ".", inputErrors,
                "같은 그룹의 보기 표시명이 중복됩니다. (" + (i + 1) + "번째 보기)");
          }
        }
        if (!batch) for (var existing : g.getValues())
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
    int added = requests.size() - requestedIds.size();
    if (g.getValues().size() + added > MAX_OPTIONS)
      throw new IllegalArgumentException("그룹당 보기는 최대 5,000개입니다.");
    if (batch) validateOrder(new ArrayList<>(requestedIds),
        g.getValues().stream().map(ProductAttributeValue::getId).toList());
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
    List<ProductAttributeValue> ordered = new ArrayList<>();
    List<ValueView> result = new ArrayList<>();
    Map<Long,ProductAttributeValue> existingById = new LinkedHashMap<>();
    Set<String> allowedKeys = new HashSet<>();
    for (var v : g.getValues()) {
      existingById.put(v.getId(), v);
      allowedKeys.add(v.getValueCode());
    }
    // A final name can still belong to a different row until Hibernate flushes.
    // Validate the original versions before any intermediate flush changes them.
    if (batch) {
      for (ValueEdit row : requests) {
        if (row.id() != null) {
          var current = existingById.get(row.id());
          if (current == null) throw new IllegalArgumentException("이 그룹에 없는 보기입니다.");
          version(row.version(), current.getRowVersion());
        }
      }
      releaseReusedLabels(requests, seen, existingById);
    }
    var newCodes = codes.valueCodes(added);
    int order = g.getValues().stream().mapToInt(ProductAttributeValue::getSortOrder).max().orElse(-10);
    var oldOrder = orderedValues(g).stream().map(ProductAttributeValue::getId).toList();
    // Appending new rows must not close pre-existing gaps or rewrite unrelated versions.
    boolean reshuffle = batch && !requests.subList(0, oldOrder.size()).stream().map(ValueEdit::id).toList().equals(oldOrder);
    for (ValueEdit request : requests) {
      if (request == null) throw new IllegalArgumentException("빈 보기입니다.");
      labels(request.labels(), 120);
      if (text(request.namePart()).length() > 160)
        throw new IllegalArgumentException("제품명 구성 문자는 최대 160자입니다.");
      ProductAttributeValue v =
          request.id() == null
              ? new ProductAttributeValue()
              : Optional.ofNullable(existingById.get(request.id()))
                  .orElseThrow(() -> new IllegalArgumentException("이 그룹에 없는 보기입니다."));
      if (request.id() != null) {
        if (!ids.add(request.id()) || !v.getGroup().getId().equals(groupId))
          throw new IllegalArgumentException("보기 ID가 중복되었거나 다른 그룹의 보기입니다.");
        if (!batch) version(request.version(), v.getRowVersion());
        if (batch && unchanged.contains(v.getId())) {
          if (reshuffle && v.getSortOrder() != ordered.size()*10) {
            v.setSortOrder(ordered.size()*10);
            v.setUpdatedBy(actor);
          }
          ordered.add(v);
          continue;
        }
      }
      Labels l =
          new Labels(
              normalizedLabel(request.labels().customer()),
              normalizedLabel(request.labels().production()),
              normalizedLabel(request.labels().management()));
      // uniqueLabels has checked the whole final group, including rows omitted by legacy callers.
      boolean fresh = request.id() == null;
      boolean moved = reshuffle && v.getSortOrder() != ordered.size() * 10;
      String name = request.namePart() == null ? l.customer() : request.namePart();
      boolean changed = fresh || !l.equals(labelsOf(v)) || !Objects.equals(name, namePart(v))
          || !text(request.guide()).equals(text(v.getAnswerGuide()))
          || !helpDisplay(request.helpDisplay()).equals(helpDisplay(v.getHelpDisplay()))
          || !Objects.equals(ProductOptionBadge.normalize(request.badge()), ProductOptionBadge.read(v.getOptionBadgeJson(),json))
          || (request.excludes()!=null && !request.excludes().equals(json.list(v.getExcludedChoicesJson(), String.class)))
          || request.active() != v.isActive();
      if (!changed) {
        if (moved) {
          v.setSortOrder(ordered.size()*10);
          v.setUpdatedBy(actor);
        }
        if (batch) ordered.add(v);
        else result.add(view(v));
        continue;
      }
      if (request.id() == null) {
        v.setGroup(g);
        v.setValueCode(newCodes.remove());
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
      if (batch) {
        if (reshuffle) v.setSortOrder(ordered.size() * 10);
        if (fresh) entityManager.persist(v);
        ordered.add(v);
      } else {
        values.saveAndFlush(v);
        result.add(view(v));
      }
    }
    if (!batch) return result;
    values.flush();
    var ownerIds = ordered.stream().map(ProductAttributeValue::getId).toList();
    var files = assets.ownedBatch("VALUE", ownerIds);
    Map<Long,List<String>> editedFiles = new LinkedHashMap<>();
    for (var entry : changes.entrySet()) {
      Long owner = ownerIds.get(entry.getKey());
      FileChange change = entry.getValue();
      var current = files.getOrDefault(owner, List.of()).stream().map(AssetView::id).sorted().toList();
      checkFiles(change,current);
      if (!sameFiles(current, change.after())) editedFiles.put(owner,change.after());
    }
    if (!editedFiles.isEmpty()) {
      assets.attachOptions(editedFiles,actor);
      files = assets.ownedBatch("VALUE", ownerIds);
    }
    for (var v : ordered) result.add(view(v, files.getOrDefault(v.getId(), List.of())));
    return result;
  }

  // Only move labels claimed by another row. Both flushes share the editor transaction.
  // Stable IDs, codes, names used for product generation, and file owners stay in place.
  private void releaseReusedLabels(List<ValueEdit> rows, Map<String,Integer> destinations,
      Map<Long,ProductAttributeValue> existing) {
    boolean staged = false;
    for (int index = 0; index < rows.size(); index++) {
      var value = existing.get(rows.get(index).id());
      if (value == null) continue;
      String[] old = {value.getCustomerLabel(), value.getProductionLabel(), value.getManagementLabel()};
      for (int field = 0; field < old.length; field++) {
        String key = field + ":" + normalizedLabel(old[field]).toLowerCase(Locale.ROOT);
        Integer destination = destinations.get(key);
        if (destination == null || destination == index) continue;
        String temporary = "swap-" + UUID.randomUUID();
        switch (field) {
          case 0 -> value.setCustomerLabel(temporary);
          case 1 -> value.setProductionLabel(temporary);
          case 2 -> value.setManagementLabel(temporary);
        }
        staged = true;
      }
    }
    if (staged) values.flush();
  }

  public record Revision(Long id, Long version) {}
  public record SortEdit(List<Revision> rows) {}
  public record Removal(String label, Long version, int options, int files, List<String> blockers,
                        List<Revision> members, List<String> attachments) {}

  private long countRefs(String sql, Long id) {
    return ((Number) entityManager.createNativeQuery(sql).setParameter(1, id).getSingleResult()).longValue();
  }

  private static void addRef(List<String> reasons, String label, long n) {
    if (n > 0) reasons.add(label + " " + n + "건");
  }

  public Removal removal(boolean group, Long id) {
    ProductAttributeValue v = group ? null : values.findWithGroupById(id).orElseThrow();
    ProductAttributeGroup g = group ? require(id) : v.getGroup();
    List<String> reasons = new ArrayList<>();
    var role = g.getSystemRole();
    if (group && BASE.contains(role.name())) reasons.add("삭제할 수 없는 기본그룹");
    addRef(reasons,"연결 제품",countRefs(group
        ? "select count(distinct product_id) from tb_pm_product_component where group_id=?1"
        : "select count(distinct product_id) from tb_pm_product_component where value_id=?1",id));
    if (group) {
      addRef(reasons,"주문 질문",components.orderQuestionCount(id));
    } else {
      for (var other : g.getValues())
        if (!id.equals(other.getId()) && json.list(other.getExcludedChoicesJson(), String.class).contains(v.getValueCode()))
          reasons.add("동시 선택 제한 · " + other.getManagementLabel());
      if (role == ProductAttributeRole.SERIES || role == ProductAttributeRole.CATEGORY) {
        boolean series = role == ProductAttributeRole.SERIES;
        addRef(reasons,"대표가격·가능 사이즈 설정",countRefs(series
            ? "select count(*) from tb_pm_series_presentation where series_value_id=?1"
            : "select count(*) from tb_pm_series_presentation where category_value_id=?1", id));
        addRef(reasons,"시리즈 이미지",countRefs(series
            ? "select count(*) from tb_pm_series_image where series_id=?1"
            : "select count(*) from tb_pm_series_image where category_id=?1", id));
        addRef(reasons,"시리즈 표시 순서",countRefs(series
            ? "select count(*) from tb_pm_series_order where series_id=?1"
            : "select count(*) from tb_pm_series_order where category_id=?1", id));
      } else if (role == ProductAttributeRole.SUBCATEGORY) {
        addRef(reasons,"중분류 담당자",countRefs("select count(*) from tb_pm_subcategory_member where value_id=?1",id));
        addRef(reasons,"제품별 담당자",countRefs("select count(*) from tb_pm_product_subcategory_member where value_id=?1",id));
        addRef(reasons,"중분류 정책",countRefs("select count(*) from tb_pm_subcategory_policy where value_id=?1",id));
      }
    }
    List<ProductAttributeValue> members = group ? orderedValues(g) : List.of(v);
    List<String> attached = new ArrayList<>();
    if (group) assets.owned("GROUP", id).forEach(a -> attached.add(a.id()));
    assets.ownedBatch("VALUE", members.stream().map(ProductAttributeValue::getId).toList())
        .values().forEach(files -> files.forEach(a -> attached.add(a.id())));
    Collections.sort(attached);
    return new Removal(group ? g.getManagementLabel() : v.getManagementLabel(),
        group ? g.getRowVersion() : v.getRowVersion(), members.size(), attached.size(), reasons,
        members.stream().map(x -> new Revision(x.getId(),x.getRowVersion())).toList(),attached);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void confirmedRemoval(boolean group, Long id, Removal expected, String actor) {
    if (expected == null) throw new IllegalArgumentException("삭제 대상을 다시 확인해 주세요.");
    remove(group,id,actor,false,expected);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void confirmedCategoryRemoval(Long id, Removal expected,String actor) {
    if (expected==null) throw new IllegalArgumentException("삭제 대상을 확인해 주세요.");
    remove(false,id,actor,true,expected);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void deleteGroup(Long id, String actor) { remove(true,id,actor,false,null); }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void deleteValue(Long id, String actor) { deleteValue(id,actor,false); }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void deleteValue(Long id, String actor, boolean categoryManagement) {
    remove(false,id,actor,categoryManagement,null);
  }

  private void remove(boolean group, Long id, String actor, boolean categoryManagement, Removal expected) {
    var v = group ? null : values.findWithGroupById(id).orElseThrow();
    var g = group ? require(id) : v.getGroup();
    if (group && BASE.contains(g.getSystemRole().name()))
      throw new IllegalArgumentException("기본그룹은 삭제할 수 없습니다.");
    if (!group && (g.getSystemRole() == ProductAttributeRole.SUBCATEGORY) != categoryManagement)
      throw new IllegalArgumentException("해당 분류의 관리 화면에서 삭제해 주세요.");
    if (group ? components.existsByGroupId(id) || components.orderQuestionCount(id)>0 : components.existsByValueId(id))
      throw new IllegalStateException("연결된 제품 또는 주문 질문이 있습니다. 삭제 대신 비활성화해 주세요.");
    if (group) requireEditableGroup(id);
    else {
      entityManager.lock(g, LockModeType.PESSIMISTIC_WRITE);
      entityManager.lock(v, LockModeType.PESSIMISTIC_WRITE);
    }
    Removal now = removal(group,id);
    if (!now.blockers().isEmpty())
      throw new IllegalStateException("삭제할 수 없습니다. " + String.join(", ",now.blockers()));
    if (!now.equals(expected))
      throw new IllegalStateException("삭제 대상이나 첨부파일이 변경되었습니다. 다시 확인해 주세요.");
    if (group) {
      assets.releaseOptions(now.members().stream().map(Revision::id).toList(),actor);
      assets.attach("GROUP",id,List.of(),actor);
      groups.delete(g);
      groups.flush();
    } else {
      assets.attach("VALUE",id,List.of(),actor);
      g.removeValue(v);
      values.delete(v);
      values.flush();
    }
  }

  private List<ProductAttributeValue> orderedValues(ProductAttributeGroup g) {
    return g.getValues().stream().sorted(Comparator.comparingInt(ProductAttributeValue::getSortOrder)
        .thenComparing(ProductAttributeValue::getId)).toList();
  }

  private List<Long> checkedIds(SortEdit change, Map<Long,Long> versions) {
    if (change == null || change.rows()==null) throw new IllegalArgumentException("순서 목록이 없습니다.");
    List<Long> ids = new ArrayList<>();
    for (var row : change.rows()) {
      if (row == null || !versions.containsKey(row.id())) throw new IllegalStateException("목록이 변경되었습니다.");
      version(row.version(),versions.get(row.id()));
      ids.add(row.id());
    }
    validateOrder(ids,new ArrayList<>(versions.keySet()));
    return ids;
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public List<Revision> sortGroups(SortEdit change,String actor) {
    var all=groups.findAllByOrderBySortOrderAscIdAsc();
    var versions=new LinkedHashMap<Long,Long>();
    all.forEach(g -> versions.put(g.getId(),g.getRowVersion()));
    return orderGroups(checkedIds(change,versions),all,actor);
  }

  private List<Revision> orderGroups(List<Long> ids,List<ProductAttributeGroup> all,String actor) {
    validateOrder(ids,all.stream().map(ProductAttributeGroup::getId).toList());
    var byId=new HashMap<Long,ProductAttributeGroup>();
    all.forEach(g -> byId.put(g.getId(),g));
    List<Integer> slots = all.stream().map(ProductAttributeGroup::getSortOrder).sorted().toList();
    boolean distinct = new HashSet<>(slots).size()==slots.size();
    for (int i=0;i<ids.size();i++) {
      int position = distinct ? slots.get(i) : i*10;
      var g=byId.get(ids.get(i));
      if (g.getSortOrder()!=position) {
        g.setSortOrder(position);
        g.setUpdatedBy(actor);
      }
    }
    groups.flush();
    return ids.stream().map(id -> new Revision(id,byId.get(id).getRowVersion())).toList();
  }

  @Transactional
  public List<GroupView> reorderGroups(List<Long> ids, String actor) {
    orderGroups(ids,groups.findAllByOrderBySortOrderAscIdAsc(),actor);
    return catalog();
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public List<Revision> sortValues(Long id,SortEdit change,String actor) {
    requireEditableGroup(id);
    var g=require(id);
    var versions=new LinkedHashMap<Long,Long>();
    g.getValues().forEach(v -> versions.put(v.getId(),v.getRowVersion()));
    return orderValues(g,checkedIds(change,versions),actor);
  }

  private List<Revision> orderValues(ProductAttributeGroup g,List<Long> ids,String actor) {
    var byId=new HashMap<Long,ProductAttributeValue>();
    g.getValues().forEach(v -> byId.put(v.getId(),v));
    validateOrder(ids,new ArrayList<>(byId.keySet()));
    List<Integer> slots = g.getValues().stream().map(ProductAttributeValue::getSortOrder).sorted().toList();
    boolean distinct = new HashSet<>(slots).size()==slots.size();
    for (int i=0;i<ids.size();i++) {
      int position = distinct ? slots.get(i) : i*10;
      var v=byId.get(ids.get(i));
      if (v.getSortOrder()!=position) {
        v.setSortOrder(position);
        v.setUpdatedBy(actor);
      }
    }
    values.flush();
    return ids.stream().map(id -> new Revision(id,byId.get(id).getRowVersion())).toList();
  }

  @Transactional
  public GroupView reorderValues(Long id,List<Long> ids,String actor) {
    requireEditableGroup(id);
    var g=require(id);
    orderValues(g,ids,actor);
    return view(g);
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
