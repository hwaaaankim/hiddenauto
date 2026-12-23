package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioCustomerDtos.*;
import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;

import com.dev.HiddenBATHAuto.model.productmaster.ProductMaster;
import com.dev.HiddenBATHAuto.enums.productmaster.ProductMasterStatus;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only collection and exact standard-configuration matching for the admin storefront. */
@Service
@Transactional(readOnly = true)
public class ProductStorefrontService {
  private final SeriesImages images;
  private final ProductStudioCustomerService customer;
  private final ProductStudioService studio;
  private final ProductStudioAssetService assets;
  private final ProductMasterCodeService codes;
  private final ProductStudioJson json;
  private final ProductPricingService pricing;
  private final ProductOrderCompanyService orderCompanies;
  private final ProductSeriesPresentationService seriesPresentations;

  public ProductStorefrontService(ProductStudioCustomerService customer, ProductStudioService studio,
      ProductStudioAssetService assets, ProductMasterCodeService codes, ProductStudioJson json,
      ProductPricingService pricing, ProductOrderCompanyService orderCompanies, ProductSeriesPresentationService seriesPresentations, SeriesImages images) {
    this.images=images;
    this.customer = customer;
    this.studio = studio;
    this.assets = assets;
    this.codes = codes;
    this.json = json;
    this.pricing = pricing;
    this.orderCompanies = orderCompanies;
    this.seriesPresentations = seriesPresentations;
  }

  public record SeriesCard(String key, String categoryKey, String category, String series,
      boolean nonStandard, Long productId, long total, List<AssetView> assets, BigDecimal representativePrice, String priceText, List<String> sizes) {}
  public record Collection(String key, String category, List<SeriesCard> series) {}
  public record SeriesDetail(SeriesCard series,ProductView representative,List<ProductCard> products,
      Configuration initialConfiguration) {
    public SeriesDetail(SeriesCard series,ProductView representative,List<ProductCard> products) {
      this(series,representative,products,null);
    }
  }
  public record DisplayRow(Long groupId, Labels group, String question, Labels answer) {}
  public record StandardOption(String key, String label, List<AssetView> assets, String guide,
      String helpDisplay, List<CatalogHelp> helpSections, List<String> choices,
      Map<String, Object> inputs, boolean absent) {}
  public record StandardQuestion(Long groupId, String key, String role, String label, Labels labels,
      String question, String guide, String control, List<StandardOption> options,
      List<Choice> choices, List<Field> fields, List<AssetView> assets,
      List<String> assetIds, String helpDisplay) {}
  public record Configuration(List<StandardQuestion> steps, StandardQuestion next,
      int totalGroups, long remaining, boolean complete, List<ProductCard> products, List<DisplayRow> display) {}

  public List<Collection> collections(boolean nonStandard) {
    return collections(nonStandard, "", "", false);
  }

  public List<Collection> collections(boolean nonStandard, String subject, String keyword, boolean activeOnly) {
    return collections(nonStandard, subject, keyword, activeOnly, orderCompanies.viewerCompany());
  }

  public List<Collection> collections(boolean nonStandard, String subject, String keyword, boolean activeOnly, Long company) {
    Set<Long> denied = activeOnly ? orderCompanies.deniedIds(company) : Set.of();
    String term = keyword.strip().toLowerCase(Locale.ROOT);
    var data = customer.showroomData(nonStandard,activeOnly,denied);
    List<Map.Entry<String,List<ProductMaster>>> matched = new ArrayList<>();
    for (var entry : data.buckets()) {
      var matches = entry.getValue().stream()
          .filter(p -> !denied.contains(p.getId()))
          .filter(p -> !activeOnly || p.getStatus() == ProductMasterStatus.ACTIVE)
          .filter(p -> term.isEmpty() || ("series".equals(subject)
              ? data.names().get(entry.getKey()).get("SERIES") : p.getProductName())
              .toLowerCase(Locale.ROOT).contains(term))
          .toList();
      if (matches.isEmpty()) continue;
      matched.add(Map.entry(entry.getKey(),matches));
    }
    if (activeOnly && nonStandard) {
      Set<Long> ready=priceReadyIds(matched.stream().flatMap(entry -> entry.getValue().stream()).toList());
      matched=matched.stream().map(entry -> Map.entry(entry.getKey(),entry.getValue().stream()
          .filter(p -> ready.contains(p.getId())).toList())).filter(entry -> !entry.getValue().isEmpty()).toList();
    }
    var mainImages=images.covers(nonStandard);
    var covers=assets.ownedBatch("PRODUCT",matched.stream().map(entry -> entry.getValue().get(0).getId()).toList());
    Map<String,List<SeriesCard>> categories=new LinkedHashMap<>();
    var displayPrices = nonStandard ? Map.<String,ProductSeriesPresentationService.View>of() : seriesPresentations.index();
    for (var entry:matched) {
      SeriesCard card=seriesCard(data,entry,nonStandard,covers.getOrDefault(entry.getValue().get(0).getId(),List.of()), displayPrices,mainImages);
      categories.computeIfAbsent(card.categoryKey(),k -> new ArrayList<>()).add(card);
    }
    return categories.entrySet().stream().map(entry ->
        new Collection(entry.getKey(), entry.getValue().get(0).category(), entry.getValue())).toList();
  }

  private SeriesCard seriesCard(ProductStudioCustomerService.ShowroomData data,
      Map.Entry<String, List<ProductMaster>> entry, boolean nonStandard,List<AssetView> cover, Map<String,ProductSeriesPresentationService.View> displayPrices, Map<String,List<String>> mainImages) {
    Map<Long, String> path = data.paths().get(entry.getKey());
    var category = path.entrySet().stream()
        .filter(p -> "CATEGORY".equals(data.groups().get(p.getKey()).role())).findFirst().orElseThrow();
    var series = path.entrySet().stream().filter(p -> "SERIES".equals(data.groups().get(p.getKey()).role())).findFirst().orElseThrow();
    var display = nonStandard ? null : displayPrices.get(category.getValue()+"|"+series.getValue());
    var names = data.names().get(entry.getKey());
    ProductMaster first = entry.getValue().get(0);
    var gallery=mainImages==null ? images.gallery(first.getId()) :
        SeriesImages.views(first.getId(),mainImages.getOrDefault(category.getValue()+"|"+series.getValue(),List.of()));
    return new SeriesCard(entry.getKey(), category.getKey() + ":" + category.getValue(),
        names.get("CATEGORY"), names.get("SERIES"), nonStandard, first.getId(),
        entry.getValue().size(), gallery.isEmpty()?cover.stream()
            .filter(AssetView::image).limit(1).toList():gallery, display == null ? null : display.price(), display == null ? "" : display.suffix(), display==null?List.of():display.sizes());
  }

  private Map.Entry<String, List<ProductMaster>> bucket(
      ProductStudioCustomerService.ShowroomData data, Long productId) {
    return data.buckets().stream().filter(entry -> entry.getValue().stream()
        .anyMatch(p -> p.getId().equals(productId))).findFirst()
        .orElseThrow(() -> new UnavailableConfiguration("시리즈를 표시할 수 없습니다. 제품의 분류 또는 옵션이 누락되었거나 비활성 상태일 수 있습니다."));
  }

  public static class UnavailableConfiguration extends IllegalArgumentException {
    public UnavailableConfiguration(String message) { super(message); }
  }

  private ProductMaster activeProduct(Long id) {
    ProductMaster product;
    try {
      product = studio.require(id);
    } catch (NoSuchElementException missingProduct) {
      throw new UnavailableConfiguration("제품이 삭제되었습니다.");
    }
    if (product.getStatus() == ProductMasterStatus.DRAFT)
      throw new UnavailableConfiguration("아직 등록 중인 제품이라 고객 발주 화면에 공개되지 않았습니다.");
    if (product.getStatus() == ProductMasterStatus.DISCONTINUED)
      throw new UnavailableConfiguration("단종된 제품이라 발주할 수 없습니다.");
    if (product.getStatus() != ProductMasterStatus.ACTIVE)
      throw new IllegalArgumentException("제품의 게시 상태를 확인해 주세요.");
    if (product.getStudioDefinitionJson() == null || product.getStudioDefinitionJson().isBlank())
      throw new UnavailableConfiguration("제품의 분류와 옵션 구성이 등록되지 않았습니다.");
    return product;
  }

  /** Image authorization needs visibility, not a full process/price evaluation per image. */
  public ProductMaster requireVisibleProduct(Long id,Long company) {
    orderCompanies.requireAllowed(id,company);
    return activeProduct(id);
  }

  public ProductMaster requireCustomerProduct(Long id) {
    ProductMaster product=activeProduct(id);
    if (product.isNonStandard()) {
      var status = pricing.verifiedStatus(List.of(id)).get(0);
      if (!status.registered() || !status.ready() || status.stale())
        throw new UnavailableConfiguration("이 제품의 가격 구성이 현재 고객용으로 공개되지 않았습니다.");
    }
    return product;
  }

  public ProductMaster requireCustomerProduct(Long id, Long company) {
    orderCompanies.requireAllowed(id, company);
    return requireCustomerProduct(id);
  }

  private Set<Long> priceReadyIds(List<ProductMaster> candidates) {
    List<Long> ids = candidates.stream()
        .filter(product -> product.getStatus() == ProductMasterStatus.ACTIVE)
        .map(ProductMaster::getId).distinct().toList();
    Set<Long> ready = new HashSet<>();
    // The shared price-status service accepts at most 200 IDs per request.
    for (int start = 0; start < ids.size(); start += 200) {
      var statuses = pricing.status(ids.subList(start, Math.min(start + 200, ids.size())));
      for (var status : statuses) {
        if (status.registered() && status.ready() && !status.stale()) ready.add(status.productId());
      }
    }
    return ready;
  }

  public SeriesDetail series(Long productId) {
    return series(productId, false);
  }

  public SeriesDetail series(Long productId, boolean activeOnly) {
    return series(productId, activeOnly, orderCompanies.viewerCompany());
  }

  public SeriesDetail series(Long productId, boolean activeOnly, Long company) {
    Set<Long> denied = activeOnly ? orderCompanies.deniedIds(company) : Set.of();
    ProductMaster anchor = activeOnly ? requireCustomerProduct(productId, company) : studio.require(productId);
    var data = customer.showroomData(anchor.isNonStandard(),activeOnly,denied);
    var entry = bucket(data, productId);
    if (activeOnly) {
      Set<Long> ready = anchor.isNonStandard() ? priceReadyIds(entry.getValue()) : Set.of();
      if (anchor.isNonStandard() && !ready.contains(productId))
        throw new IllegalArgumentException("현재 고객용으로 공개되지 않은 비규격 제품입니다.");
      entry = Map.entry(entry.getKey(), entry.getValue().stream()
          .filter(p -> !denied.contains(p.getId()) && p.getStatus() == ProductMasterStatus.ACTIVE
              && (!anchor.isNonStandard() || ready.contains(p.getId()))).toList());
    }
    // Standard prices are deliberately withheld until all configuration questions are answered.
    var cover=assets.owned("PRODUCT",entry.getValue().get(0).getId());
    return new SeriesDetail(seriesCard(data,entry,anchor.isNonStandard(),cover,anchor.isNonStandard()?Map.of():seriesPresentations.index(),null),
        activeOnly?studio.customerDetail(productId):studio.detail(productId),
        anchor.isNonStandard()?cards(data,entry.getValue()):List.of(),
        activeOnly && !anchor.isNonStandard()?configuration(data,entry.getValue(),Map.of()):null);
  }

  public Configuration configure(Long productId, Map<Long, String> selections) {
    return configure(productId, selections, false);
  }

  public Configuration configure(Long productId, Map<Long, String> selections, boolean activeOnly) {
    return configure(productId, selections, activeOnly, orderCompanies.viewerCompany());
  }

  public Configuration configure(Long productId, Map<Long, String> selections, boolean activeOnly, Long company) {
    Set<Long> denied = activeOnly ? orderCompanies.deniedIds(company) : Set.of();
    if (selections == null || selections.size() > 200 || selections.entrySet().stream()
        .anyMatch(e -> e.getKey() == null || e.getValue() == null || e.getValue().length() > 200))
      throw new IllegalArgumentException("규격 옵션 선택값을 확인해 주세요.");
    ProductMaster anchor = activeOnly ? requireCustomerProduct(productId, company) : studio.require(productId);
    if (anchor.isNonStandard())
      throw new UnavailableConfiguration("비규격 제품은 제품별 맞춤 구성에서 선택해 주세요.");
    var data = customer.showroomData(false,activeOnly,denied);
    List<ProductMaster> scope = bucket(data, productId).getValue();
    if (activeOnly) scope = scope.stream().filter(p -> !denied.contains(p.getId()) && p.getStatus() == ProductMasterStatus.ACTIVE).toList();
    return configuration(data,scope,selections);
  }

  private Configuration configuration(ProductStudioCustomerService.ShowroomData data,
      List<ProductMaster> scope,Map<Long,String> selections) {
    if (scope.isEmpty()) throw new UnavailableConfiguration("발주 가능한 제품이 없습니다.");
    // Saved product composition order, with later models' additional groups appended deterministically.
    Set<Long> ordered = new LinkedHashSet<>();
    scope.forEach(p -> data.definitions().get(p.getId()).forEach(v -> ordered.add(v.groupId())));
    List<GroupView> groups = ordered.stream().map(data.groups()::get)
        // Developer attributes never become customer questions. If hidden specifications
        // distinguish otherwise matching products, keep those products as final candidates.
        .filter(g -> g.askQuestion() && !Set.of("CATEGORY", "SUBCATEGORY", "SERIES").contains(g.role()))
        .toList();
    Set<Long> valid = groups.stream().map(GroupView::id).collect(Collectors.toSet());
    if (!valid.containsAll(selections.keySet()))
      throw new UnavailableConfiguration("이 시리즈에 없는 옵션 그룹입니다. 옵션을 다시 구성해 주세요.");
    List<ProductMaster> remaining = scope;
    List<StandardQuestion> steps = new ArrayList<>();
    List<DisplayRow> display = new ArrayList<>();
    for (GroupView g : groups) {
      StandardQuestion question = question(g, remaining, data.definitions());
      String picked = selections.get(g.id());
      if (picked == null) {
        if (selections.size() != steps.size())
          throw new UnavailableConfiguration("앞 질문부터 순서대로 선택해 주세요.");
        display.add(new DisplayRow(g.id(), g.labels(), g.question(), null));
        return new Configuration(steps, question, groups.size(), remaining.size(), false, List.of(), display);
      }
      if (question.options().stream().noneMatch(o -> o.key().equals(picked)))
        throw new UnavailableConfiguration("앞서 선택한 옵션과 조합할 수 없습니다. 이 질문부터 다시 선택해 주세요.");
      steps.add(question);
      remaining = remaining.stream().filter(p -> picked.equals(optionKey(
          variant(data.definitions().get(p.getId()), g.id())))).toList();
      if (remaining.isEmpty())
        throw new UnavailableConfiguration("선택하신 조합으로 등록된 규격제품이 없습니다. 다른 옵션이나 규격을 선택해 주세요.");
      Variant selected = variant(data.definitions().get(remaining.get(0).getId()), g.id());
      display.add(new DisplayRow(g.id(), g.labels(), g.question(), new Labels(
          variantLabel(g, selected, "customer"), variantLabel(g, selected, "production"),
          variantLabel(g, selected, "management"))));
    }
    return new Configuration(steps, null, groups.size(), remaining.size(), true,
        cards(data,remaining), display);
  }

  private List<ProductCard> cards(ProductStudioCustomerService.ShowroomData data,List<ProductMaster> products) {
    var media=assets.ownedBatch("PRODUCT",products.stream().map(ProductMaster::getId).toList());
    return products.stream().map(p -> customer.card(p,data.definitions().get(p.getId()),data.groups(),true,
        media.getOrDefault(p.getId(),List.of()))).toList();
  }

  private String label(Labels labels, String role) {
    String value = switch (role) {
      case "production" -> labels.production();
      case "management" -> labels.management();
      default -> labels.customer();
    };
    return value == null || value.isBlank() ? labels.customer() : value;
  }

  private String fieldValue(Control control, Object raw) {
    return control == Control.FILE && raw instanceof List<?> files ? files.size() + "개 파일"
        : raw instanceof Number n ? new BigDecimal(n.toString()).stripTrailingZeros().toPlainString()
        : String.valueOf(raw);
  }

  private String variantLabel(GroupView g, Variant v, String role) {
    if (v == null) return "해당 없음";
    List<String> labels = new ArrayList<>();
    for (ValueView value : g.values())
      if (v.valueIds() != null && v.valueIds().contains(value.id())) labels.add(label(value.labels(), role));
    Map<String, Object> inputs = v.inputs() == null ? Map.of() : v.inputs();
    for (Field f : g.fields()) if (inputs.containsKey(f.key()))
      labels.add(label(f.labels(), role) + ": " + fieldValue(g.control(), inputs.get(f.key()))
          + (f.unit() == null || f.unit().isBlank() ? "" : " " + f.unit()));
    return labels.isEmpty() ? "기본 구성" : String.join(" / ", labels);
  }

  private Variant variant(List<Variant> variants, Long groupId) {
    return variants.stream().filter(v -> groupId.equals(v.groupId())).findFirst().orElse(null);
  }

  private String optionKey(Variant variant) {
    if (variant == null) return "ABSENT";
    return "V:" + codes.configurationHash(json.write(customer.canonical(Map.of(
        "values", variant.valueIds() == null ? List.of() : variant.valueIds(),
        "inputs", variant.inputs() == null ? Map.of() : variant.inputs()))));
  }

  private Map<String, Object> wireInputs(Variant variant) {
    Map<String, Object> result = new LinkedHashMap<>();
    if (variant != null && variant.inputs() != null) variant.inputs().forEach((key, value) ->
        result.put(key, value instanceof Number n
            ? new BigDecimal(n.toString()).stripTrailingZeros().toPlainString() : value));
    return result;
  }

  private Field selectionField(Field f, boolean required, Control control, List<StandardOption> present) {
    BigDecimal min = f.min(), max = f.max();
    if (control == Control.NUMBER) {
      List<BigDecimal> values = present.stream().map(option -> option.inputs().get(f.key()))
          .filter(Objects::nonNull).map(value -> new BigDecimal(value.toString())).toList();
      if (!values.isEmpty()) {
        min = values.stream().min(BigDecimal::compareTo).orElseThrow();
        max = values.stream().max(BigDecimal::compareTo).orElseThrow();
      }
    }
    return new Field(f.key(), f.labels(), f.namePart(), required, f.allowNegative(), min, max,
        f.step(), f.minLength(), f.maxLength(), f.format(), f.unit(), f.extensions(), f.minFiles(),
        f.maxFiles(), f.maxFileMB(), f.guide(), f.bundleKey(), f.assetIds(), f.helpDisplay(), f.placeholder(), f.useDefault());
  }

  private StandardQuestion question(GroupView g, List<ProductMaster> scope,
      Map<Long, List<Variant>> definitions) {
    Map<String, Variant> distinct = new LinkedHashMap<>();
    for (ProductMaster p : scope) {
      Variant v = variant(definitions.get(p.getId()), g.id());
      distinct.putIfAbsent(optionKey(v), v);
    }
    // Only real products remaining after preceding answers form the next question domain.
    List<StandardOption> options = distinct.entrySet().stream().map(entry -> {
      Variant v = entry.getValue();
      if (v == null) return new StandardOption(entry.getKey(), "해당 없음", List.of(), null,
          "ALWAYS", List.of(), List.of(), Map.of(), true);
      List<AssetView> media = new ArrayList<>();
      List<CatalogHelp> help = new ArrayList<>();
      List<String> selected = new ArrayList<>();
      for (ValueView value : g.values()) if (v.valueIds() != null && v.valueIds().contains(value.id())) {
        selected.add(value.key()); media.addAll(value.assets());
        help.add(new CatalogHelp(value.labels().customer(), value.guide(), value.assets(), value.helpDisplay()));
      }
      Map<String, Object> inputs = v.inputs() == null ? Map.of() : v.inputs();
      for (Field f : g.fields()) if (inputs.containsKey(f.key())) {
        List<AssetView> fieldMedia = g.assets().stream()
            .filter(a -> f.assetIds() != null && f.assetIds().contains(a.id())).toList();
        help.add(new CatalogHelp(f.labels().customer(), f.guide(), fieldMedia, f.helpDisplay()));
      }
      return new StandardOption(entry.getKey(), variantLabel(g, v, "customer"),
          media.stream().distinct().toList(), null, "ALWAYS", help, selected, wireInputs(v), false);
    }).toList();
    Set<String> usedChoices = options.stream().flatMap(option -> option.choices().stream()).collect(Collectors.toSet());
    List<Choice> choices = g.values().stream().filter(value -> value.active() && usedChoices.contains(value.key()))
        .map(value -> new Choice(value.key(), value.labels(), value.namePart(),
            value.assets().stream().map(AssetView::id).toList(), value.guide(), value.helpDisplay(), null, value.excludes(), value.badge())).toList();
    List<StandardOption> present = options.stream().filter(o -> !o.absent()).toList();
    Set<String> usedFields = present.stream().flatMap(o -> o.inputs().keySet().stream()).collect(Collectors.toSet());
    List<Field> fields = g.fields().stream().filter(f -> usedFields.contains(f.key()))
        .map(f -> selectionField(f, present.stream().allMatch(o -> o.inputs().containsKey(f.key())), g.control(), present)).toList();
    Map<String, AssetView> media = new LinkedHashMap<>();
    Set<String> usedMedia = ProductStudioMedia.questionAssets(g).stream().map(AssetView::id)
        .collect(Collectors.toSet());
    fields.stream().flatMap(field -> (field.assetIds() == null ? List.<String>of() : field.assetIds()).stream())
        .forEach(usedMedia::add);
    g.assets().stream().filter(asset -> usedMedia.contains(asset.id())).forEach(a -> media.put(a.id(), a));
    g.values().stream().filter(value -> value.active() && usedChoices.contains(value.key()))
        .flatMap(value -> value.assets().stream()).forEach(a -> media.put(a.id(), a));
    if (g.control() == Control.FILE) for (StandardOption option : present)
      for (Object raw : option.inputs().values()) if (raw instanceof List<?> ids)
        for (Object id : ids) try {
          AssetView file = assets.view(assets.require(String.valueOf(id))); media.put(file.id(), file);
        } catch (NoSuchElementException ignored) { /* Existing specification can still be identified. */ }
    return new StandardQuestion(g.id(), g.key(), g.role(), g.labels().customer(), g.labels(),
        g.question(), g.guide(), g.control().name(), options, choices, fields,
        new ArrayList<>(media.values()), ProductStudioMedia.questionAssets(g).stream().map(AssetView::id).toList(),
        g.helpDisplay());
  }
}
