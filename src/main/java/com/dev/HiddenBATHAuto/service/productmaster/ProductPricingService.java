package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import com.dev.HiddenBATHAuto.enums.productmaster.ProductMasterStatus;
import com.dev.HiddenBATHAuto.model.productmaster.*;
import com.dev.HiddenBATHAuto.repository.productmaster.*;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductPricingService {
  private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ProductPricingService.class);
  private final ProductMasterRepository products;
  private final ProductAttributeGroupRepository attributeGroups;
  private final ProductActualRepository actuals;
  private final ProductStudioService studio;
  private final ProductStudioJson json;
  private final ProductStudioAssetService assets;

  public Evaluation testProcess(Long id, Map<String, Answer> answers) {
    return studio.evaluateTest(id, answers);
  }
  private final EntityManager entityManager;

  public Context context(Long id) { return context(require(id), true); }

  private Context context(ProductMaster product, boolean exhaustive) {
    Long id = product.getId();
    Process process = process(product);
    List<String> issues = readyIssues(product, process, exhaustive);
    Definition definition = read(product);
    String fingerprint = fingerprint(process, studio.fixedAnswers(product));
    List<PricingGroup> groups = pricingGroups(product, process);
    boolean stale = definition != null && (!Objects.equals(definition.schemaFingerprint(), fingerprint)
        || !ProductPricingEngine.validate(process, groups, definition).isEmpty()
        || !participationErrors(groups, definition).isEmpty());
    boolean processReady = issues.isEmpty();
    if (stale) issues.add("프로세스 또는 가격영향 설정이 변경되었습니다. 기존 가격 항을 편집하고 현재 구성으로 전체 검증·테스트한 뒤 다시 저장해 주세요.");
    return new Context(id, product.getRowVersion(), processReady, List.copyOf(issues), process,
        studio.fixedAnswers(product), groups, fingerprint, definition != null, stale, definition);
  }

  public List<Status> status(List<Long> ids) {
    return status(ids, false);
  }

  // A failed diagnostic must never be interpreted as proof that a customer's saved option is obsolete.
  public List<Status> verifiedStatus(List<Long> ids) {
    return status(ids, true);
  }

  private List<Status> status(List<Long> ids, boolean propagateFailure) {
    if (ids == null || ids.size() > 200 || ids.stream().anyMatch(Objects::isNull))
      throw new IllegalArgumentException("가격 등록상태는 제품 ID 200개 이하로 조회해 주세요.");
    Map<Long, ProductMaster> byId = products.findAllById(new LinkedHashSet<>(ids)).stream()
        .collect(Collectors.toMap(ProductMaster::getId, p -> p));
    return ids.stream().map(id -> {
      ProductMaster p = byId.get(id);
      if (p == null) return new Status(id, false, false, false, "제품을 찾을 수 없습니다.");
      try {
        Process process = process(p);
        Definition definition = read(p);
        List<String> issues = readyIssues(p, process, false);
        List<PricingGroup> groups = pricingGroups(p, process);
        boolean stale = definition != null && (!Objects.equals(definition.schemaFingerprint(), fingerprint(process, studio.fixedAnswers(p)))
            || !ProductPricingEngine.validate(process, groups, definition).isEmpty()
            || !participationErrors(groups, definition).isEmpty());
        return new Status(id, definition != null, issues.isEmpty() && !stale, stale,
            stale ? "프로세스·가격영향 변경 확인 필요" : issues.isEmpty() ? definition == null ? "미등록" : "등록됨" : String.join(" / ", issues));
      } catch (RuntimeException ex) {
        if (propagateFailure) throw ex;
        log.warn("가격계산 상태 확인 실패: productId={}", id);
        return new Status(id, !text(p.getStudioPriceJson()).isBlank(), false, true,
            "저장된 프로세스·가격계산식 설정을 확인해 주세요.");
      }
    }).toList();
  }

  @Transactional
  public Context save(Long id, SaveRequest request, String actor) {
    if (request == null || request.definition() == null) throw new IllegalArgumentException("가격계산식이 필요합니다.");
    ProductMaster p = products.findForUpdate(id).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    ProductStudioAttributeService.version(request.version(), p.getRowVersion());
    lockImpactGroups(p);
    Process process = process(p);
    requireReady(p, process);
    Definition definition = request.definition();
    Definition savedPricing = read(p);
    ProductPricingInput.check(definition, savedPricing);
    List<String> relationErrors = ProductPricingEngine.newRelationErrors(process, definition, savedPricing);
    if (!relationErrors.isEmpty()) throw new IllegalArgumentException(String.join(" / ", relationErrors));
    requireFingerprint(p, process, definition);
    List<String> errors = ProductPricingEngine.validate(process, pricingGroups(p, process), definition);
    if (!errors.isEmpty()) throw new IllegalArgumentException(String.join(" / ", errors));
    requireCoverage(p, process, definition);
    Calculation test = calculate(p, process, definition, definition.testAnswers());
    if (!test.complete()) throw new IllegalArgumentException("테스트 입력을 완료하고 계산 결과를 확인해 주세요. " + String.join(" / ", test.errors()));
    Definition clean = testFileCounts(process, new Definition(1, definition.schemaFingerprint(), definition.terms(), test.evaluation().answers()));
    p.setStudioPriceJson(json.write(clean));
    p.setUpdatedBy(actor);
    assets.deleteOwned("PRICE_TEST", id);
    products.saveAndFlush(p);
    return context(p, false);
  }

  @Transactional
  public Context delete(Long id, Long version, String actor) {
    ProductMaster p = products.findForUpdate(id).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
    ProductStudioAttributeService.version(version, p.getRowVersion());
    p.setStudioPriceJson(null);
    p.setUpdatedBy(actor);
    assets.deleteOwned("PRICE_TEST", id);
    products.saveAndFlush(p);
    return context(id);
  }

  public Calculation evaluate(Long id, com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.EvaluateRequest request) {
    return evaluate(id, request, false);
  }

  public Calculation evaluate(Long id, com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.EvaluateRequest request, boolean termOnly) {
    if (request == null) throw new IllegalArgumentException("가격 테스트 입력이 필요합니다.");
    if (termOnly && request.definition()==null) throw new IllegalArgumentException("개별 테스트할 항을 선택하세요.");
    ProductMaster p = require(id);
    Process process = process(p);
    requireReadyFast(p, process);
    Definition definition = request.definition() == null ? read(p) : request.definition();
    if (definition == null) throw new IllegalArgumentException("가격계산식을 먼저 등록해 주세요.");
    requireFingerprint(p, process, definition);
    if (request.definition()!=null) ProductPricingInput.check(definition, read(p));
    // An explicit draft can test one term while editing. Only the stored formula must
    // still meet participation requirements after a shared group's price flag changes.
    if (request.definition() == null) requireSavedParticipation(p, process, definition);
    Map<String, Answer> answers = new LinkedHashMap<>(map(request.answers()));
    answers.putAll(studio.fixedAnswers(p));
    if (!process.diagrams().isEmpty()) {
      var evaluated = ProductStudioEngine.evaluateWithDiagrams(process, answers);
      if (!evaluated.complete()) return new Calculation(null, false, evaluated.errors(), List.of(), evaluated);
      answers = new LinkedHashMap<>(evaluated.answers());
    }
    return ProductPricingEngine.preview(process, pricingGroups(p, process), definition, answers, request.definition() != null, termOnly);
  }

  /** Draft diagnostics use the same process and price interpreters as saving and actual pricing. */
  public Validation diagnose(Long id, com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.EvaluateRequest request) {
    return diagnose(id, request, false);
  }

  public Validation diagnose(Long id, com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.EvaluateRequest request, boolean draft) {
    if (request == null || request.definition() == null) throw new IllegalArgumentException("검증할 가격계산식이 필요합니다.");
    ProductMaster relationProduct = require(id);
    Definition savedPricing = read(relationProduct);
    ProductPricingInput.check(request.definition(), savedPricing);
    List<String> relationErrors = ProductPricingEngine.newRelationErrors(process(relationProduct), request.definition(), savedPricing);
    if (!relationErrors.isEmpty()) throw new IllegalArgumentException(String.join(" / ", relationErrors));
    ProductMaster p = require(id);
    Process process = process(p);
    requireReadyFast(p, process);
    requireFingerprint(p, process, request.definition());
    Validation processValidation = studio.validateProcess(id, process);
    if (!processValidation.valid() || !processValidation.exhaustive()) return processValidation;
    Validation priceValidation = ProductPricingCoverage.validateRegistration(process, pricingGroups(p, process),
        request.definition(), studio.fixedAnswers(p), draft);
    List<Issue> issues = new ArrayList<>(processValidation.issues());
    issues.addAll(priceValidation.issues());
    return new Validation(priceValidation.valid(), priceValidation.exhaustive(), priceValidation.scenarios(), List.copyOf(new LinkedHashSet<>(issues)));
  }

  public List<CopySource> copySources(Long id) {
    ProductMaster target = require(id);
    Process targetProcess = process(target);
    requireReady(target, targetProcess);
    if (read(target) != null) throw new IllegalStateException("가격계산식이 없는 제품에서만 불러오기를 사용합니다. 등록된 식을 먼저 삭제해 주세요.");
    String signature = copySignature(target, targetProcess);
    return products.findAll((root, query, b) -> b.and(b.isTrue(root.get("nonStandard")),
        b.isNotNull(root.get("studioPriceJson")), b.notEqual(root.get("id"), id)))
        .stream().filter(p -> copySourceCompatible(p, signature)).sorted(Comparator.comparing(ProductMaster::getProductName).thenComparing(ProductMaster::getId))
        .map(p -> new CopySource(p.getId(), p.getProductName(), p.getCatalogCode(), p.getRowVersion())).toList();
  }

  private boolean copySourceCompatible(ProductMaster candidate, String targetSignature) {
    try {
      Process process = process(candidate);
      Definition definition = read(candidate);
      if (definition == null || !readyIssues(candidate, process, false).isEmpty()
          || !targetSignature.equals(copySignature(candidate, process))
          || !Objects.equals(definition.schemaFingerprint(), fingerprint(process, studio.fixedAnswers(candidate)))
          || !ProductPricingEngine.validate(process, pricingGroups(candidate, process), definition).isEmpty()) return false;
      Validation coverage = ProductPricingCoverage.validateRegistration(process, pricingGroups(candidate, process),
          definition, studio.fixedAnswers(candidate), false);
      return coverage.valid() && coverage.exhaustive();
    } catch (RuntimeException ex) {
      log.warn("가격계산 불러오기 후보 제외: productId={}", candidate.getId());
      return false;
    }
  }

  @Transactional
  public Context copy(Long id, CopyRequest request, String actor) {
    if (request == null || request.sourceProductId() == null || id.equals(request.sourceProductId()))
      throw new IllegalArgumentException("불러올 원제품을 선택해 주세요.");
    // Lock both products in global ID order so simultaneous copies cannot deadlock.
    Map<Long, ProductMaster> locked = new HashMap<>();
    List.of(id, request.sourceProductId()).stream().sorted().forEach(productId -> locked.put(productId,
        products.findForUpdate(productId).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."))));
    ProductMaster target = locked.get(id), source = locked.get(request.sourceProductId());
    ProductStudioAttributeService.version(request.version(), target.getRowVersion());
    ProductStudioAttributeService.version(request.sourceVersion(), source.getRowVersion());
    if (read(target) != null) throw new IllegalStateException("이미 가격계산식이 있습니다. 기존 식을 삭제한 뒤 불러와 주세요.");
    lockImpactGroups(target);
    copyPricingToNewProduct(source, target, actor);
    products.saveAndFlush(target);
    return context(target, false);
  }

  /** Caller holds both product locks (or a locked source and a newly created target).
   * The transaction also owns product/process/file copying; any validation failure rolls it back.
   */
  @Transactional
  public void copyPricingToNewProduct(ProductMaster source, ProductMaster target, String actor) {
    if (source == null || target == null || Objects.equals(source.getId(), target.getId()))
      throw new IllegalArgumentException("원제품과 복사할 제품을 확인해 주세요.");
    if (read(target) != null)
      throw new IllegalStateException("이미 가격계산식이 있습니다. 기존 식을 삭제한 뒤 불러와 주세요.");
    lockImpactGroups(target);
    Process targetProcess = process(target), sourceProcess = process(source);
    requireReady(target, targetProcess);
    requireReady(source, sourceProcess);
    Definition sourceDefinition = read(source);
    if (sourceDefinition == null) throw new IllegalArgumentException("원제품에 등록한 가격계산식이 없습니다.");
    requireFingerprint(source, sourceProcess, sourceDefinition);
    List<String> sourceErrors = ProductPricingEngine.validate(sourceProcess, pricingGroups(source, sourceProcess), sourceDefinition);
    if (!sourceErrors.isEmpty()) throw new IllegalArgumentException("원제품 가격계산식을 확인해 주세요. " + String.join(" / ", sourceErrors));
    if (!copySignature(target, targetProcess).equals(copySignature(source, sourceProcess)))
      throw new IllegalArgumentException("그룹·옵션·고정 선택값·입력묶음·프로세스 분기·입력제한이 모두 같은 경우에만 가격계산식을 복사할 수 있습니다.");
    Definition copied = ProductPricingCompatibility.remap(sourceDefinition, sourceProcess, targetProcess,
        fingerprint(targetProcess, studio.fixedAnswers(target)));
    List<String> errors = ProductPricingEngine.validate(targetProcess, pricingGroups(target, targetProcess), copied);
    if (!errors.isEmpty()) throw new IllegalArgumentException(String.join(" / ", errors));
    requireCoverage(target, targetProcess, copied);
    Calculation test = calculate(target, targetProcess, copied, copied.testAnswers());
    if (!test.complete()) throw new IllegalArgumentException("복사한 테스트 입력이 현재 프로세스에서 유효하지 않습니다. " + String.join(" / ", test.errors()));
    target.setStudioPriceJson(json.write(testFileCounts(targetProcess, copied)));
    target.setUpdatedBy(actor);
  }

  /** Advisory preview; final copy re-runs validation inside the source product transaction. */
  public List<String> productCopyIssues(ProductMaster source, Process proposed, Map<String, Answer> nextFixed) {
    List<String> issues = new ArrayList<>();
    Definition definition = read(source);
    if (definition == null) return List.of("원제품에 등록된 가격계산식이 없습니다.");
    Process original = process(source);
    issues.addAll(readyIssues(source, original, false));
    issues.addAll(ProductPricingEngine.validate(original, pricingGroups(source, original), definition));
    issues.addAll(participationErrors(pricingGroups(source, original), definition));
    if (!Objects.equals(definition.schemaFingerprint(), fingerprint(original, studio.fixedAnswers(source))))
      issues.add("원제품의 프로세스가 가격계산식 저장 이후 변경되었습니다. 가격계산식을 검증·저장한 뒤 복사해 주세요.");
    issues.addAll(ProductStudioCopyPolicy.priceDifferences(original, proposed, definition,
        studio.fixedAnswers(source), nextFixed));
    return List.copyOf(issues);
  }

  /** Product-copy-only projection: omitting an unrelated question must not forbid valid pricing. */
  @Transactional
  public void copySelectedPricingToNewProduct(ProductMaster source, ProductMaster target,
      Process sourceProjection, boolean copyTests, String actor) {
    if (read(target) != null) throw new IllegalStateException("복사 대상에 이미 가격계산식이 있습니다.");
    lockImpactGroups(target);
    Process original = process(source), targetProcess = process(target);
    requireReady(source, original);
    // A selected subset stays DRAFT for review, but its copied formula still needs full validation.
    Validation processValidation = ProductStudioEngine.validate(targetProcess, studio.fixedAnswers(target));
    if (!processValidation.valid() || !processValidation.exhaustive())
      throw new IllegalArgumentException("복사 대상의 프로세스 검증을 완료할 수 없습니다. "
          + processValidation.issues().stream().filter(i -> "ERROR".equals(i.severity()))
              .map(Issue::message).limit(10).collect(Collectors.joining(" / ")));
    Definition definition = read(source);
    if (definition == null) throw new IllegalArgumentException("원제품에 등록된 가격계산식이 없습니다.");
    requireFingerprint(source, original, definition);
    List<String> errors = ProductPricingEngine.validate(original, pricingGroups(source, original), definition);
    if (!errors.isEmpty()) throw new IllegalArgumentException("원제품 가격계산식 오류: " + String.join(" / ", errors));
    requireCoverage(source, original, definition);
    // Caller has already validated the selected dependency closure before cloning attachments.
    Definition projected = ProductStudioCopyPolicy.retainTestAnswers(definition, sourceProjection);
    // The projection already contains the replacement fixed classifications. Stored test
    // answers still belong to the source: replace those fixed answers before key remapping.
    // Otherwise an unrelated category/series change can pass the copy plan but fail here
    // because its old value key no longer exists in the projected question. A changed
    // multi-select classification must use all target choices, not a positional subset.
    Map<String, Answer> projectedTests = new LinkedHashMap<>();
    if (copyTests) {
      projectedTests.putAll(map(projected.testAnswers()));
      projectedTests.putAll(studio.fixedAnswers(target));
    }
    projected = new Definition(projected.schemaVersion(), projected.schemaFingerprint(),
        projected.terms(), projectedTests);
    Definition copied = ProductPricingCompatibility.remap(projected, sourceProjection, targetProcess,
        fingerprint(targetProcess, studio.fixedAnswers(target)));
    errors = ProductPricingEngine.validate(targetProcess, pricingGroups(target, targetProcess), copied);
    if (!errors.isEmpty()) throw new IllegalArgumentException("복사할 가격계산식 오류: " + String.join(" / ", errors));
    requireCoverage(target, targetProcess, copied);
    Map<String, Answer> tests = Map.of();
    if (copyTests) {
      Calculation test = calculate(target, targetProcess, copied, copied.testAnswers());
      if (!test.complete()) throw new IllegalArgumentException("복사한 테스트 입력을 확인해 주세요. " + String.join(" / ", test.errors()));
      tests = test.evaluation().answers();
    }
    target.setStudioPriceJson(json.write(testFileCounts(targetProcess, new Definition(copied.schemaVersion(), copied.schemaFingerprint(), copied.terms(), tests))));
    target.setUpdatedBy(actor);
  }

  public List<ActualCalculation> actuals(Long id) {
    ProductMaster p = require(id);
    Process process = process(p);
    Definition definition = read(p);
    List<String> ready = readyIssues(p, process, false);
    if (definition == null) ready.add("원제품에 가격계산식이 등록되지 않았습니다.");
    else if (!Objects.equals(definition.schemaFingerprint(), fingerprint(process, studio.fixedAnswers(p))))
      ready.add("등록한 가격계산식과 현재 프로세스가 다릅니다.");
    List<PricingGroup> groups = definition != null && ready.isEmpty() ? pricingGroups(p, process) : List.of();
    if (definition != null && ready.isEmpty()) {
      ready.addAll(ProductPricingEngine.validate(process, groups, definition));
      ready.addAll(participationErrors(groups, definition));
    }
    Map<String, Answer> fixed = studio.fixedAnswers(p);
    return actuals.findByProductIdOrderByIdDesc(id).stream().map(a -> {
      if (!ready.isEmpty()) return new ActualCalculation(a.getId(), null, false, List.copyOf(ready), List.of(), null);
      try {
        Map<String, Answer> stored = new LinkedHashMap<>(answers(a));
        stored.putAll(fixed);
        Calculation calculation = ProductPricingEngine.checkInputBindings(
            ProductPricingEngine.calculateValidated(process, definition, stored), groups, definition);
        return actualResult(a.getId(), calculation);
      } catch (RuntimeException ex) {
        log.warn("실제품 가격계산 실패: actualId={}", a.getId());
        return new ActualCalculation(a.getId(), null, false,
            List.of("저장된 실제품 사양을 확인해 주세요."), List.of(), null);
      }
    }).toList();
  }

  public ActualCalculation actual(Long id, Long actualId) {
    ProductActual actual = actuals.findById(actualId).orElseThrow(() -> new NoSuchElementException("실제품을 찾을 수 없습니다."));
    if (!actual.getProduct().getId().equals(id)) throw new NoSuchElementException("해당 제품에 소속된 실제품이 아닙니다.");
    ProductMaster p = require(id);
    Process process = process(p);
    requireReadyFast(p, process);
    Definition definition = read(p);
    if (definition == null) throw new IllegalArgumentException("원제품에 가격계산식을 먼저 등록해 주세요.");
    requireFingerprint(p, process, definition);
    requireSavedParticipation(p, process, definition);
    return actualResult(actualId, calculate(p, process, definition, answers(actual)));
  }

  private ActualCalculation actualResult(Long id, Calculation c) {
    return new ActualCalculation(id, c.total(), c.complete(), c.errors(), c.terms(), c.evaluation());
  }
  private Map<String, Answer> answers(ProductActual a) {
    return json.read(a.getAnswersJson(), new TypeReference<Map<String, Answer>>() {});
  }
  private Calculation calculate(ProductMaster p, Process process, Definition definition, Map<String, Answer> submitted) {
    return calculate(p, process, definition, submitted, false);
  }

  private Calculation calculate(ProductMaster p, Process process, Definition definition, Map<String, Answer> submitted, boolean partialDraft) {
    Map<String, Answer> answers = new LinkedHashMap<>(map(submitted));
    answers.putAll(studio.fixedAnswers(p));
    List<PricingGroup> groups = pricingGroups(p, process);
    return partialDraft ? ProductPricingEngine.calculateDraft(process, groups, definition, answers)
        : ProductPricingEngine.calculate(process, groups, definition, answers);
  }

  public void assertProcessChangeAllowed(ProductMaster product, Process proposed) {
    if (actuals.existsByProductId(product.getId()))
      throw new IllegalStateException("소속 실 제품이 있어 프로세스를 변경할 수 없습니다. 제품 복사 후 수정해 주세요.");
    // Keep existing prices as an editable draft. Fingerprint checks prevent stale prices from use.
  }

  public boolean isMediaOnlyProcessChange(ProductMaster product, Process proposed) {
    Definition current = read(product);
    if (current == null) return false;
    Process before = process(product);
    return Objects.equals(current.schemaFingerprint(), fingerprint(before, studio.fixedAnswers(product)))
        && canRetainPrice(product, before, proposed, current);
  }

  private boolean sameProcessStructure(Process current, Process proposed) {
    return Objects.equals(canonical(ProductStudioMedia.withoutProcessAssets(current)),
        canonical(ProductStudioMedia.withoutProcessAssets(proposed)));
  }

  private boolean canRetainPrice(ProductMaster product, Process before, Process proposed, Definition definition) {
    if (sameProcessStructure(before, proposed)) return true;
    if (!ProductStudioCopyPolicy.sameExceptQuestionOrder(before, proposed)) return false;
    Map<String, Answer> fixed = studio.fixedAnswers(product);
    Validation processValidation = ProductStudioEngine.validate(proposed, fixed);
    if (!processValidation.valid() || !processValidation.exhaustive()
        || !ProductPricingEngine.validate(proposed, pricingGroups(product, proposed), definition).isEmpty()) return false;
    Validation coverage = ProductPricingCoverage.validateRegistration(proposed, pricingGroups(product, proposed), definition, fixed, false);
    return coverage.valid() && coverage.exhaustive()
        && (map(definition.testAnswers()).isEmpty() || calculate(product, proposed, definition, definition.testAnswers()).complete());
  }

  /** Media-only edits carry the existing valid formula forward; structural edits retain it as stale. */
  @Transactional
  public void reconcileProcessMedia(ProductMaster product, Process proposed) {
    Definition current = read(product);
    if (current == null) return;
    Process before = process(product);
    Map<String, Answer> fixed = studio.fixedAnswers(product);
    if (!Objects.equals(current.schemaFingerprint(), fingerprint(before, fixed))
        || !canRetainPrice(product, before, proposed, current)) return;
    Definition updated = sameProcessStructure(before, proposed)
        ? ProductPricingCompatibility.reconcileProcessMedia(current, before, proposed, fixed)
        : new Definition(current.schemaVersion(), fingerprint(proposed, fixed), current.terms(), current.testAnswers());
    if (updated != current) product.setStudioPriceJson(json.write(updated));
  }

  void reclassify(ProductMaster product, Process before, Process after, Map<String,Answer> oldFixed, String category) {
    Definition current = read(product);
    if (current == null) return;
    if (!Objects.equals(current.schemaFingerprint(),fingerprint(before,oldFixed)))
      throw new IllegalStateException("기존 가격식의 프로세스가 변경되었습니다. 가격식 검증 후 중분류를 변경해 주세요.");
    Map<String,Answer> fixed=studio.fixedAnswers(product);
    Map<String,Answer> tests=new LinkedHashMap<>(map(current.testAnswers()));
    if(tests.containsKey(category)) tests.put(category,fixed.get(category));
    Definition revised=new Definition(current.schemaVersion(),fingerprint(after,fixed),current.terms(),tests);
    Validation check=ProductPricingCoverage.validateRegistration(after,pricingGroups(product,after),revised,fixed,false);
    if (!check.valid() || !check.exhaustive()) throw new IllegalArgumentException("기존 가격식과 중분류 변경이 충돌합니다. " + check.issues());
    product.setStudioPriceJson(json.write(revised));
  }

  public void assertProductChangeAllowed(ProductMaster product, List<Variant> proposed) {
    if (!Objects.equals(canonical(studio.variants(product)), canonical(proposed))
        && actuals.existsByProductId(product.getId()))
      throw new IllegalStateException("소속 실 제품이 있어 제품 구성을 변경할 수 없습니다. 제품 복사 후 수정해 주세요.");
  }

  public boolean groupHasDiagram(Long groupId) {
    return products.findAll((root,query,b) -> {
      query.distinct(true);
      return b.and(b.isNotNull(root.get("studioProcessJson")),b.equal(root.join("components").get("group").get("id"),groupId));
    }).stream().anyMatch(product -> {var process=process(product);return process.questions().stream()
        .anyMatch(q -> Objects.equals(q.groupId(),groupId) && process.diagrams().containsKey(q.key()));});
  }
  public void assertGroupPriceImpactCanDisable(Long groupId) {
    if(groupHasDiagram(groupId))throw new IllegalStateException("이 그룹을 사용하는 제품에 웹다이어그램 응답이 있습니다. 제품 프로세스에서 도면 응답을 먼저 해제해 주세요.");
    if (groupParticipates(groupId))
      throw new IllegalStateException("이 그룹은 등록된 제품 가격계산식의 항에서 사용 중입니다. 해당 가격계산식을 삭제하거나 이 그룹의 항을 제거한 뒤 가격영향을 해제해 주세요.");
  }

  public boolean groupParticipates(Long groupId) {
    return products.findAll((root, query, b) -> {
      query.distinct(true);
      return b.and(b.isNotNull(root.get("studioPriceJson")),
          b.equal(root.join("components").get("group").get("id"), groupId));
    }).stream().anyMatch(p -> {
      Set<String> groupKeys = process(p).questions().stream().filter(q -> Objects.equals(q.groupId(), groupId))
          .map(Question::key).collect(Collectors.toSet());
      return list(read(p).terms()).stream().anyMatch(t -> t != null && (groupKeys.contains(t.groupKey())
          || t.optionTarget() != null && groupKeys.contains(t.optionTarget().groupKey())
          || groupKeys.stream().anyMatch(key -> !ProductPricingEngine.numericFieldReferences(t, key).isEmpty())));
    });
  }

  private ProductMaster require(Long id) {
    return products.findById(id).orElseThrow(() -> new NoSuchElementException("제품을 찾을 수 없습니다."));
  }
  private Process process(ProductMaster p) {
    return p.getStudioProcessJson() == null ? studio.defaultProcess(studio.variants(p))
        : json.read(p.getStudioProcessJson(), Process.class);
  }
  private Definition read(ProductMaster p) {
    if (text(p.getStudioPriceJson()).isBlank()) return null;
    Process process = process(p);
    Definition stored = json.read(p.getStudioPriceJson(), Definition.class);
    var fixed = studio.fixedAnswers(p);
    String current = fingerprint(process, fixed);
    if (!Objects.equals(current, stored.schemaFingerprint())
        && (ProductPricingCompatibility.matchesR5(stored.schemaFingerprint(), process, fixed)
            || ProductPricingCompatibility.matchesDiagramR1(stored.schemaFingerprint(), process, fixed))) {
      stored = new Definition(stored.schemaVersion(), current, stored.terms(), stored.testAnswers());
    }
    return testFileCounts(process, stored);
  }

  // File-presence branches and minimum file counts must replay without an asset reference.
  private Definition testFileCounts(Process process, Definition definition) {
    Map<String, Answer> tests = new LinkedHashMap<>(map(definition.testAnswers()));
    for (Question q : list(process.questions())) {
      Answer answer = tests.get(q.key());
      if (q.fixed() || q.control() != Control.FILE || answer == null) continue;
      Map<String, Object> fields = new LinkedHashMap<>();
      for (Field f : list(q.fields())) {
        Object value = map(answer.fields()).get(f.key());
        if (value instanceof List<?> files) {
          List<String> slots = new ArrayList<>();
          for (int i = 0; i < files.size(); i++) slots.add("test-file-count-" + (i + 1));
          fields.put(f.key(), slots);
        }
      }
      tests.put(q.key(), new Answer(List.of(), fields));
    }
    return new Definition(definition.schemaVersion(), definition.schemaFingerprint(), definition.terms(), tests);
  }
  private Set<Long> impactGroups(ProductMaster p) {
    return p.getComponents().stream().map(ProductComponent::getGroup).filter(g -> g.getSystemRole() != com.dev.HiddenBATHAuto.enums.productmaster.ProductAttributeRole.SUBCATEGORY && g.isPriceImpact())
        .map(ProductAttributeGroup::getId).collect(Collectors.toSet());
  }
  private List<PricingGroup> pricingGroups(ProductMaster p, Process process) {
    return ProductPricingEngine.groups(process, impactGroups(p));
  }
  private List<String> participationErrors(List<PricingGroup> groups, Definition definition) {
    return ProductPricingEngine.participationIssues(groups, definition, false).stream()
        .filter(issue -> "ERROR".equals(issue.severity())).map(Issue::message).toList();
  }
  private void requireSavedParticipation(ProductMaster p, Process process, Definition definition) {
    List<String> errors = participationErrors(pricingGroups(p, process), definition);
    if (!errors.isEmpty()) throw new IllegalStateException(
        "가격영향 설정이 변경되어 등록한 가격계산식을 다시 확인해야 합니다. " + String.join(" / ", errors));
  }
  private void lockImpactGroups(ProductMaster p) {
    p.getComponents().stream().map(c -> c.getGroup().getId()).distinct().sorted().forEach(id -> {
      ProductAttributeGroup group = attributeGroups.findById(id).orElseThrow(() -> new NoSuchElementException("그룹을 찾을 수 없습니다."));
      entityManager.lock(group, LockModeType.PESSIMISTIC_READ);
      entityManager.refresh(group);
    });
  }
  private List<String> readyIssues(ProductMaster p, Process process, boolean exhaustive) {
    List<String> issues = new ArrayList<>();
    if (!p.isNonStandard()) issues.add("비규격 제품에만 가격계산식을 등록합니다.");
    if (p.getStatus() == ProductMasterStatus.DRAFT || p.getStudioProcessJson() == null)
      issues.add("프로세스 구성을 완료하고 검증·사용중 저장한 제품만 가격계산식을 등록합니다.");
    if (issues.isEmpty()) {
      if (exhaustive) {
        Validation validation = studio.validateProcess(p.getId(), process);
        if (!validation.valid() || !validation.exhaustive()) {
          issues.add("현재 프로세스의 분기·입력제한 검증을 완료할 수 없습니다.");
          issues.addAll(validation.issues().stream().filter(i -> "ERROR".equals(i.severity())).map(Issue::message).limit(10).toList());
        }
      } else issues.addAll(ProductStudioEngine.structure(process).stream().filter(i -> "ERROR".equals(i.severity())).map(Issue::message).limit(5).toList());
    }
    if (issues.isEmpty() && pricingGroups(p, process).stream()
        .noneMatch(g -> g.control() == Control.NUMBER || choice(g.control())))
      issues.add("가격 항을 구성할 숫자입력형·선택형 가격영향 그룹이 없습니다. 그룹의 가격영향 설정을 확인해 주세요.");
    return issues;
  }
  private void requireCoverage(ProductMaster product, Process process, Definition definition) {
    Validation validation = ProductPricingCoverage.validateRegistration(process, pricingGroups(product, process),
        definition, studio.fixedAnswers(product), false);
    if (!validation.valid() || !validation.exhaustive()) {
      String details = validation.issues().stream().filter(issue -> "ERROR".equals(issue.severity()))
          .map(Issue::message).distinct().limit(12).collect(Collectors.joining(" / "));
      throw new IllegalArgumentException("프로세스와 가격계산식의 연결을 확인해 주세요. "
          + (details.isBlank() ? "전체 경로 검증을 완료할 수 없습니다." : details));
    }
  }

  /** Publication has already passed exhaustive validation; interactive reads evaluate the real path. */
  private void requireReadyFast(ProductMaster p, Process process) {
    List<String> issues = readyIssues(p, process, false);
    if (!issues.isEmpty()) throw new IllegalStateException(String.join(" / ", issues));
  }

  private void requireReady(ProductMaster p, Process process) {
    List<String> issues = readyIssues(p, process, true);
    if (!issues.isEmpty()) throw new IllegalStateException(String.join(" / ", issues));
  }
  private void requireFingerprint(ProductMaster p, Process process, Definition definition) {
    if (!Objects.equals(definition.schemaFingerprint(), fingerprint(process, studio.fixedAnswers(p))))
      throw new IllegalStateException("프로세스가 변경되었습니다. 화면을 새로고침하고 현재 그룹·옵션·입력묶음에 맞춰 가격계산식을 다시 확인해 주세요.");
  }

  private String fingerprint(Process process, Map<String, Answer> fixed) {
    return ProductPricingCompatibility.fingerprint(process, fixed);
  }
  private String copySignature(ProductMaster p, Process process) {
    return ProductPricingCompatibility.signature(process, studio.fixedAnswers(p), impactGroups(p));
  }
  private Object canonical(Object value) { return ProductPricingCompatibility.canonical(value); }
}
