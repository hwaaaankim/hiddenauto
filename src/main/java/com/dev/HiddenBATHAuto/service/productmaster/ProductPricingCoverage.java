package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Validates price definitions against reachable process paths. Sampling partitions the process
 * domains at both process and price predicates, using the original interpreter for visibility and
 * dynamic bounds. Auxiliary predicates never change or persist the customer's process.
 */
public final class ProductPricingCoverage {
  private static final int MAX_PRICE_VISITS = 1_000_000;

  private ProductPricingCoverage() {}

  /** Draft editing permits unconnected groups; saving/copying requires participation per numeric group. */
  public static Validation validateRegistration(Process process, List<PricingGroup> groups,
      Definition definition, Map<String, Answer> fixedAnswers, boolean draft) {
    Validation coverage = validate(process, groups, definition, fixedAnswers, !draft);
    // Editing a formula is not publishing it. Monetary witnesses must remain visible,
    // but they must not prevent adding the next independent term or its conditions.
    List<Issue> issues = coverage.issues().stream().map(issue -> draft
        && Set.of("PRICE_TERM_MONEY_LIMIT", "PRICE_TOTAL_MONEY_LIMIT", "PRICE_TABLE_GAP", "PRICE_BRANCH_GAP", "PRICE_AXIS_RANGE", "PRICE_UNREACHABLE_TERM", "PRICE_NUMERIC_PATH_UNUSED").contains(issue.code())
        ? new Issue("WARNING", issue.code(), issue.location(),
            "작성 중 안내: 이 항은 초안에 반영할 수 있습니다. 최종 저장 전 아래 범위·단가·조건을 확인해야 합니다. "
                + issue.message(), issue.target()) : issue).collect(Collectors.toCollection(ArrayList::new));
    issues.addAll(ProductPricingEngine.participationIssues(groups, definition, draft));
    issues.addAll(unusedChoices(process, groups, definition));
    return new Validation(coverage.exhaustive() && issues.stream().noneMatch(i -> "ERROR".equals(i.severity())),
        coverage.exhaustive(), coverage.scenarios(), List.copyOf(issues));
  }

  public static Validation validate(Process process, List<PricingGroup> groups,
      Definition definition, Map<String, Answer> fixedAnswers) {
    return validate(process, groups, definition, fixedAnswers, true);
  }

  private record Measured(ProductPricingValidationPlan.Part part, BigDecimal floor) {}
  private record Pair(Measured left, Measured right) {}

  private static boolean piecewise(ProductPricingValidationPlan.Part part) {
    return part.definition().terms().stream().noneMatch(t -> t.type()==TermType.MULTIPLY
        || list(t.adjustments()).stream().anyMatch(a -> a.above().useInput()
            || a.values().stream().anyMatch(AdjustmentValue::useInput)));
  }

  // Projected questions already include upstream rule, diagram, limit and
  // expression dependencies. Sharing one orders the work, never proves exclusion.
  private static Pair related(List<Measured> measured) {
    Pair best = null;
    int score = 0;
    int size = Integer.MAX_VALUE;
    for (Measured debit : measured) {
      if (debit.floor().signum()>=0) continue;
      Set<String> inputs = new HashSet<>();
      for (Question q : debit.part().process().questions()) if (!q.fixed()) inputs.add(q.key());
      for (Measured other : measured) {
        if (other == debit) continue;
        int weight = 0;
        for (Question q : other.part().process().questions()) if (inputs.contains(q.key()))
          weight = Math.max(weight, choice(q.control()) ? 3 : 1);
        for (Term a : debit.part().definition().terms())
          for (Term b : other.part().definition().terms()) {
            if (!Objects.equals(a.groupKey(),b.groupKey())) continue;
            boolean sameFields = !list(a.fieldKeys()).isEmpty() && list(a.fieldKeys()).equals(list(b.fieldKeys()));
            weight = Math.max(weight, sameFields ? 6 : 4);
          }
        if (weight == 0) continue;
        if (other.floor().signum()<0) weight += 16;
        else if (other.floor().signum()>0) weight += 8;
        int cost = other.part().process().questions().size()+debit.part().process().questions().size();
        if (weight>score || weight==score && cost<size) {
          best = new Pair(debit,other);
          score = weight;
          size = cost;
        }
      }
    }
    return best;
  }

  // Try to produce a concrete counterexample. Never accept a definition from
  // this search. A missing answer or failed replay leaves the proof outstanding.
  private static boolean counterexample(Process process, Definition definition,
      Map<String,Answer> fixed, Map<String,Answer> projection, List<Issue> issues, Budget budget) {
    return replay(process,definition,fixed,projection,map(definition.testAnswers()),issues,budget)
        || (!map(definition.testAnswers()).isEmpty() && !budget.expired()
            && replay(process,definition,fixed,projection,Map.of(),issues,budget));
  }

  // A saved answer can add optional charges or select a more expensive branch.
  // Rebuild from the projected choices alone as well, using normal validation.
  private static boolean replay(Process process, Definition definition, Map<String,Answer> fixed,
      Map<String,Answer> projection, Map<String,Answer> defaults, List<Issue> issues, Budget budget) {
    Map<String,Answer> candidate = new LinkedHashMap<>(defaults);
    candidate.putAll(projection);
    candidate.putAll(map(fixed));
    Evaluation prefix = new Evaluation(List.of(), Map.of(), List.of(), true);
    for (int i=0; i<process.questions().size(); i++) {
      if (!budget.next()) return false;
      Evaluation next = ProductStudioEngine.appendValidationQuestion(process,candidate,prefix);
      QuestionState state = next.questions().get(i);
      Question q = state.question();
      if (!state.visible() && !q.fixed()) candidate.remove(q.key());
      if (!state.errors().isEmpty() && state.visible() && !q.fixed()) {
        try {
          List<Answer> options = ProductStudioEngine.samples(q,state.required(),state.allowed(),process);
          if (options.size()>MAX_SCENARIOS) return false;
          for (Answer sample : options) {
            if (!budget.next()) return false;
            candidate.put(q.key(),sample);
            next = ProductStudioEngine.appendValidationQuestion(process,candidate,prefix);
            if (next.questions().get(i).errors().isEmpty()) break;
          }
        } catch (IllegalArgumentException unsupported) { return false; }
      }
      if (!next.errors().isEmpty()) return false;
      prefix = next;
    }
    if (confirmedFailure(process,definition,candidate,issues)) return true;
    // Counts without an actual layout are insufficient for an error witness.
    // Try one full-height strip per variant. Failure only leads to further validation.
    for (QuestionState state : prefix.questions()) {
      var config = process.diagrams().get(state.question().key());
      if (!state.visible() || config == null || state.question().fixed()) continue;
      for (var variant : config.variants()) {
        if (!budget.next()) return false;
        Answer layout = ProductDiagramEngine.stripCandidate(config,variant,prefix.answers());
        if (layout == null) continue;
        candidate.put(state.question().key(),layout);
        if (confirmedFailure(process,definition,candidate,issues)) return true;
      }
    }
    return false;
  }

  private static boolean confirmedFailure(Process process, Definition definition,
      Map<String,Answer> candidate, List<Issue> issues) {
    Evaluation evaluated = ProductStudioEngine.evaluateWithDiagrams(process,candidate);
    if (!evaluated.complete() || !evaluated.errors().isEmpty()) return false;
    Calculation check = ProductPricingEngine.calculateEvaluated(definition,evaluated);
    if (check.errors().size()!=1 || !ProductPricingMoneyDiagnostics.monetary(check.errors().get(0))) return false;
    for (Issue issue : ProductPricingMoneyDiagnostics.issues(definition,check)) {
      if (!"PRICE_TOTAL_MONEY_LIMIT".equals(issue.code())) continue;
      String example = process.questions().stream().filter(q -> !q.fixed()
          && (choice(q.control()) || q.control()==Control.NUMBER) && evaluated.answers().containsKey(q.key())
          && !blank(evaluated.answers().get(q.key())))
          .map(q -> label(q) + ": " + ProductStudioEngine.answerExample(q,evaluated.answers().get(q.key())))
          .collect(Collectors.joining(" / "));
      issues.add(new Issue("ERROR",issue.code(),issue.location(),issue.message()+"\n재현 입력(선택·숫자): "+example,issue.target()));
      return true;
    }
    return false;
  }

  private static Validation validate(Process process, List<PricingGroup> groups,
      Definition definition, Map<String, Answer> fixedAnswers, boolean publish) {
    List<Issue> issues = new ArrayList<>();
    List<Issue> structure = ProductStudioEngine.structure(process);
    if (!structure.isEmpty()) return new Validation(false, false, 0, structure);
    List<String> definitionErrors = ProductPricingEngine.validate(process, groups, definition);
    if (!definitionErrors.isEmpty()) {
      for (String message : definitionErrors) add(issues, "PRICE_STRUCTURE", "가격계산식", message);
      return new Validation(false, false, 0, List.copyOf(issues));
    }
    definition = ProductPricingBranches.expand(definition);
    issues.addAll(ProductStudioArithmetic.priceRanges(process, definition));
    // A projection may omit unrelated questions, but must never hide an invalid original
    // process. The full process is checked first, including SUM bounds and unreachable rules.

    Map<String, Set<String>> references = ProductPricingEngine.numericReferences(groups, definition);
    Map<String, Issue> bindingIssues = new LinkedHashMap<>();
    Validation processValidation = ProductStudioEngine.validateWithObserver(process, fixedAnswers, (state, answers) -> {
      Issue issue = ProductPricingEngine.numericPathIssue(state, references.get(state.question().key()));
      if (issue == null) return;
      String signature = state.question().key() + ":" + state.allowed().stream().sorted().collect(Collectors.joining(","));
      bindingIssues.putIfAbsent(signature, new Issue(issue.severity(), issue.code(), issue.location(),
          issue.message() + " 재현 경로: " + ProductStudioEngine.answerExample(state.question(), state.answer())
              + " / " + process.questions().stream().filter(q -> !q.key().equals(state.question().key()) && answers.containsKey(q.key()))
                  .map(q -> label(q) + ": " + ProductStudioEngine.answerExample(q, answers.get(q.key()))).collect(Collectors.joining("; ")),
          issue.target()));
    });
    if (!processValidation.valid() || !processValidation.exhaustive()) return processValidation;
    // Preserve unreachable-question warnings as well as pricing failures.
    issues.addAll(processValidation.issues());
    issues.addAll(bindingIssues.values());
    List<ProductPricingValidationPlan.Part> parts = ProductPricingValidationPlan.build(process, definition, fixedAnswers);
    Set<String> hit = new HashSet<>();
    Set<String> moneyIssues = new HashSet<>();
    Map<String, Issue> advisories = new LinkedHashMap<>();
    long scenarios = 0;
    BigDecimal maximumTotal = BigDecimal.ZERO, minimumTotal = BigDecimal.ZERO;
    boolean uncertainLower = false;
    Map<String,Answer> positiveInputs = new LinkedHashMap<>();
    Map<String,Answer> mergedMinimum = new LinkedHashMap<>();
    List<Map<String,Answer>> discounts = new ArrayList<>();
    boolean exhaustive = true, correlatedTotals = false, sumCoupledQuantity = false;
    Set<String> reportedRanges = new HashSet<>();
    List<Measured> measured = new ArrayList<>();
    int refinements = 0;
    Budget budget = new Budget();
    budget.parts = parts.size();
    for (ProductPricingValidationPlan.Part part : parts) {
      budget.beginPart();
      Probe probe = new Probe(part.process(), groups, part.definition(), issues, budget, moneyIssues);
      probe.finalTotal = publish && parts.size() == 1;
      var bound = ProductPricingValidationPlan.conservativeBound(part);
      if (publish) { probe.inspectVariableDiscounts(); probe.protectDerived(bound); }
      probe.walk(0, new LinkedHashMap<>(part.fixed()));
      scenarios += probe.scenarios;
      if (publish && probe.exhaustive && probe.minimumTotal == null
          && issues.stream().noneMatch(i -> "ERROR".equals(i.severity())))
        add(issues, "PRICE_EMPTY_DOMAIN", part.name(), "이 묶음에서 정상 계산된 입력을 찾지 못해 저장을 보류했습니다.");
      hit.addAll(probe.hitTerms);
      reportedRanges.addAll(probe.rangeIssues);

      boolean derivedQuantity=part.definition().terms().stream().anyMatch(t -> t.type()==TermType.MULTIPLY
          && part.process().questions().stream().anyMatch(q -> q.key().equals(t.groupKey()) && ProductStudioArithmetic.numeric(q)));
      // SUM and derived quantities can vary inside a representative cell.
      // Retain a conservative floor instead of treating their samples as extrema.
      boolean variable = bound.sumCoupledQuantity() || (derivedQuantity && !probe.exactDerived) || probe.unresolvedCoupling;
      BigDecimal floor = probe.minimumTotal == null ? BigDecimal.ZERO : probe.minimumTotal;
      if (variable) {
        uncertainLower |= bound.discountLimit().signum() > 0;
        floor = floor.min(bound.discountLimit().negate());
      }
      minimumTotal = minimumTotal.add(floor);
      if (publish && !variable && probe.minimumTotal != null && probe.minimumTotal.compareTo(probe.maximumTotal)<0 && piecewise(part))
        measured.add(new Measured(part, floor));
      if (floor.signum()>0) positiveInputs.putAll(probe.minimumAnswers);
      mergedMinimum.putAll(probe.minimumAnswers);
      if (floor.signum()<0) discounts.add(probe.minimumAnswers);
      if(derivedQuantity && (bound.unsafeIntermediate() || bound.total().compareTo(ProductPricingEngine.MAX_MONEY)>0)
          && !probe.exactDerived && issues.stream().noneMatch(i->"ERROR".equals(i.severity()))) {
        exhaustive=false;
        issues.add(new Issue("ERROR","PRICE_VALIDATION_LIMIT",part.name(),
            "연동 수량의 금액 상한을 확인하지 못했습니다. 이 항의 원본 숫자 범위·단가·배율을 확인하세요. 실제 초과로 판정하지 않았습니다.",
            "terms."+part.definition().terms().get(0).key()));
      }
      // Predicate witnesses are exact for table/fixed amounts. A raw numeric quantity
      // coupled by a SUM limit can attain its product maximum inside a predicate cell.
      if (bound.sumCoupledQuantity()) {
        sumCoupledQuantity = true;
        maximumTotal = maximumTotal.add(bound.total());
        if (bound.unsafeIntermediate() || bound.total().compareTo(ProductPricingEngine.MAX_MONEY) > 0) {
          exhaustive = false;
          issues.add(new Issue("ERROR", "PRICE_VALIDATION_LIMIT", part.name(),
              "‘" + part.name() + "’은 합계(SUM) 입력제한과 입력 수량 곱셈이 함께 연결되어 있습니다. "
                  + "표 경계의 대표값 검사만으로 구간 내부의 최대 금액이 허용 한도 이내인지 확인할 수 없습니다. "
                  + "이 결과를 실제 금액 초과로 단정하지는 않지만 미검증 상태로 등록하지 않습니다. "
                  + "실제 허용할 입력 최대값·곱할 단가·배율을 확인하고 항을 하나씩 점검한 뒤 전체 검사를 다시 진행하세요.",
              "terms." + part.definition().terms().get(0).key()));
        }
      } else maximumTotal = maximumTotal.add(derivedQuantity && !probe.exactDerived ? bound.total().max(probe.maximumTotal) : probe.maximumTotal);
      advisories.putAll(probe.advisories);
      if (!probe.exhaustive) {
        exhaustive = false;
        limit(issues, part, probe, budget);
        break;
      }
    }
    // Independently maximising each component is a conservative upper bound. It can
    // exceed the monetary limit for mutually exclusive branches even if every real
    // total is valid. In that case verify correlated combinations; do not reject an
    // unattainable bound as an actual overflow and do not waive the total-price check.
    if (exhaustive && issues.stream().noneMatch(i -> "ERROR".equals(i.severity())) && sumCoupledQuantity
        && maximumTotal.compareTo(ProductPricingEngine.MAX_MONEY) > 0) {
      exhaustive = false;
      issues.add(new Issue("ERROR", "PRICE_VALIDATION_LIMIT", "합계 제한과 최종 금액",
          "합계(SUM) 입력제한과 수량 곱셈이 연결된 항들의 최종 금액 상한을 확인하지 못했습니다. "
              + "각 항의 표 경계 대표값만 확인하면 구간 내부에서 더 커지는 최종 금액을 놓칠 수 있어 등록을 중단합니다. "
              + "이는 실제 입력이 금액 한도를 초과했다고 단정하는 오류가 아닙니다. 각 항의 실제 허용 최대값·단가·배율을 확인하고 전체 검사를 다시 진행하세요.",
          "terms." + definition.terms().get(0).key()));
    }
    // Each original component contributes exactly once. A minimum over the same
    // inputs for two whole components is a lower bound on every full path, even
    // when their separate minima occur at incompatible dimensions or choices.
    // Even when an axis is uncovered, diagnose a concrete negative total on
    // covered cells. An axis error remains blocking regardless of this result.
    boolean uncovered = issues.stream().anyMatch(i -> "PRICE_AXIS_RANGE".equals(i.code()));
    while (publish && exhaustive && minimumTotal.signum() < 0 && parts.size()-refinements > 2
        && issues.stream().noneMatch(i -> "ERROR".equals(i.severity()) && !"PRICE_AXIS_RANGE".equals(i.code()))) {
      Pair pair = related(measured);
      if (pair == null) break;
      Set<String> keys = new LinkedHashSet<>();
      for (Measured m : List.of(pair.left(),pair.right()))
        for (Term term : m.part().definition().terms()) keys.add(term.key());
      List<Term> selected = definition.terms().stream().filter(t -> keys.contains(t.key())).toList();
      Definition subset = new Definition(definition.schemaVersion(), definition.schemaFingerprint(),
          selected, definition.testAnswers());
      var combined = ProductPricingValidationPlan.build(process, subset, fixedAnswers, true);
      if (combined.size()!=1 || !combined.get(0).definition().terms().equals(selected)
          || selected.size()!=pair.left().part().definition().terms().size()
              + pair.right().part().definition().terms().size()) break;
      var part = combined.get(0);
      budget.beginPart();
      Probe joined = new Probe(part.process(), groups, part.definition(), issues, budget, moneyIssues);
      joined.rangeIssues.addAll(reportedRanges);
      joined.finalTotal = false;
      joined.inspectVariableDiscounts();
      joined.protectDerived(ProductPricingValidationPlan.conservativeBound(part));
      joined.walk(0, new LinkedHashMap<>(part.fixed()));
      scenarios += joined.scenarios;
      if (!joined.exhaustive) {
        exhaustive = false;
        limit(issues, part, joined, budget);
        break;
      }
      if (joined.minimumTotal == null || joined.unresolvedCoupling || !joined.hitTerms.containsAll(keys)) break;
      if (uncovered) {
        if (joined.minimumTotal.signum()<0)
          counterexample(process,definition,fixedAnswers,joined.minimumAnswers,issues,budget);
        break;
      }
      BigDecimal previous = pair.left().floor().add(pair.right().floor());
      BigDecimal lower = previous.max(joined.minimumTotal);
      minimumTotal = minimumTotal.subtract(previous).add(lower);
      measured.remove(pair.left());
      measured.remove(pair.right());
      measured.add(new Measured(part,lower));
      refinements++;
      if (minimumTotal.signum()<0 && lower.signum()<0) {
        Map<String,Answer> candidate = new LinkedHashMap<>(positiveInputs);
        candidate.putAll(joined.minimumAnswers);
        if (counterexample(process,definition,fixedAnswers,candidate,issues,budget)) break;
        if (!candidate.equals(joined.minimumAnswers)
            && counterexample(process,definition,fixedAnswers,joined.minimumAnswers,issues,budget)) break;
      }
    }
    // A projected minimum never establishes an error on its own. Replay it on the
    // original process before the expensive joint walk. A successful replay cannot
    // establish safety; it only supplies a concrete counterexample when negative.
    if (publish && exhaustive && minimumTotal.signum()<0 && parts.size()>1 &&
        issues.stream().noneMatch(i -> "ERROR".equals(i.severity()))) {
      for (Map<String,Answer> discount : List.copyOf(discounts)) {
        Map<String,Answer> candidate = new LinkedHashMap<>(positiveInputs);
        candidate.putAll(discount);
        if (!candidate.equals(discount)) discounts.add(candidate);
      }
      discounts.add(0,mergedMinimum);
      discounts.add(Map.of());
      for (Map<String,Answer> projection : discounts) {
        if (counterexample(process,definition,fixedAnswers,projection,issues,budget)) break;
      }
    }
    if (publish && exhaustive && issues.stream().noneMatch(i -> "ERROR".equals(i.severity())) && (maximumTotal.compareTo(ProductPricingEngine.MAX_MONEY) > 0 || minimumTotal.signum() < 0) && parts.size() > 1) {
      correlatedTotals = true;
      budget.beginPart();
      var joint = ProductPricingValidationPlan.build(process, definition, fixedAnswers, true).get(0);
      Probe correlated = new Probe(joint.process(), groups, joint.definition(), issues, budget, moneyIssues);
      correlated.finalTotal = true;
      correlated.inspectVariableDiscounts();
      correlated.protectDerived(ProductPricingValidationPlan.conservativeBound(joint));
      correlated.walk(0, new LinkedHashMap<>(joint.fixed()));
      uncertainLower |= correlated.unresolvedCoupling;
      scenarios += correlated.scenarios;
      if (!correlated.exhaustive) {
        exhaustive = false;
        limit(issues, new ProductPricingValidationPlan.Part(definition, process, map(fixedAnswers),
            "전체 금액의 동시 적용"), correlated, budget);
      }
    }
    if (publish && exhaustive && minimumTotal.signum()<0 && uncertainLower
        && issues.stream().noneMatch(i -> "ERROR".equals(i.severity()))) {
      exhaustive = false;
      issues.add(new Issue("ERROR", "PRICE_VALIDATION_LIMIT", "차감 금액과 수량 연동",
          "입력 수량 또는 합계 제약과 연결된 차감 항의 최저 합계를 보장할 수 없습니다. 입력 상한과 차감 구간을 확인하세요. 실제 음수 발생으로 판정한 것은 아닙니다."));
    }
    if (budget.expired() && exhaustive) {
      exhaustive = false;
      issues.add(new Issue("ERROR","PRICE_VALIDATION_LIMIT","최종 금액 확인",
          budget.stop + ". 검사가 끝나지 않아 등록을 보류했습니다. 입력한 초안은 유지됩니다."));
    }
    if (exhaustive) for (Term term : definition.terms()) {
      if (!hit.contains(term.key())) {
        String owner = term.branchScope() == null ? term.key() : term.branchScope().ownerKey();
        if (issues.stream().noneMatch(i -> i.code().equals("PRICE_UNREACHABLE_TERM") && Objects.equals(i.target(), "terms." + owner)))
          issues.add(new Issue("ERROR", "PRICE_UNREACHABLE_TERM", term.name(),
              "현재 프로세스의 어떤 허용 경로에서도 이 항이 적용되지 않습니다. 숫자 질문이 기본 숨김이면 해당 질문을 표시하는 분기 연결이 필요합니다. 항의 입력묶음·선택 보기와 적용 조건도 같은 경로를 가리키는지 확인해 주세요.", "terms." + owner));
      }
    }
    if (exhaustive && scenarios == 0) add(issues, "PRICE_EMPTY_DOMAIN", "가격 검증",
        "가격계산을 검증할 수 있는 완성된 프로세스 경로가 없습니다.");
    issues.addAll(advisories.values().stream().limit(50).toList());
    if (advisories.size() >= 50) issues.add(new Issue("WARNING", "PRICE_ADVISORY_LIMIT", "확인 안내",
        "조건 누락·동시 가산 안내가 많아 대표 50개를 표시했습니다. 안내한 조건을 정리한 뒤 다시 검사하면 나머지 사례를 확인할 수 있습니다."));
    if (exhaustive && issues.stream().noneMatch(i -> "ERROR".equals(i.severity()))
        && (parts.size() > 1 || parts.get(0).process().questions().size() < process.questions().size()))
      issues.add(new Issue("INFO", "PRICE_VALIDATION_PARTITIONED", "검사 방법",
          "계산에 연결된 질문·분기·입력제한을 유지하여 " + parts.size() + "개 검증 묶음으로 나누어 확인했습니다. "
              + "확인한 대표 입력 " + scenarios + "건은 각 묶음의 검사 건수 합계이며 모든 질문의 조합을 곱한 경로 수가 아닙니다. "
              + (budget.continuations == 0 ? "" : "완료한 경로 다음부터 "+budget.continuations+"회 이어서 검사했습니다. ")
              + (refinements == 0 ? "" : "공통 입력을 사용하는 항을 " + refinements + "회 함께 재검사했습니다. ")
              + (correlatedTotals ? "최종 합계는 항의 동시 적용 조합까지 검사했습니다. " : "각 묶음의 금액 범위를 확인했습니다. ")
              + "검증 묶음: " + parts.stream().map(ProductPricingValidationPlan.Part::name).collect(Collectors.joining(" / "))));
    return new Validation(issues.stream().noneMatch(i -> "ERROR".equals(i.severity())) && exhaustive, exhaustive,
        scenarios, List.copyOf(issues));
  }

  private static void limit(List<Issue> issues, ProductPricingValidationPlan.Part part, Probe probe, Budget budget) {
    List<String> owners=part.definition().terms().stream().filter(t -> ProductPricingEngine.role(t)==TermRole.PRICE)
        .map(t->t.branchScope()==null?t.key():t.branchScope().ownerKey()).distinct().toList();
    String target = owners.size()==1 ? "terms."+owners.get(0) : null;
    String tables = part.definition().terms().stream().filter(ProductPricingEngine::matrix)
        .map(t -> t.name() + " (" + t.xAxis().headers().size()
            + (t.yAxis() == null ? "개 기준" : " × " + t.yAxis().headers().size() + "개 표 기준") + ")")
        .collect(Collectors.joining(" / "));
    String adjustments = part.definition().terms().stream().flatMap(t -> list(t.adjustments()).stream())
        .map(a -> a.name() + " (" + (a.axis().headers().size() + 1) + "개 더하기·곱하기 구간)")
        .collect(Collectors.joining(" / "));
    issues.add(new Issue("ERROR", "PRICE_VALIDATION_LIMIT", part.name(),
        "검사 한도에 도달해 저장을 보류했습니다. ‘" + part.name() + "’의 연결된 입력·분기 검증을 완료하지 못했습니다. "
            + (probe.limitDetail.isBlank() ? "" : probe.limitDetail + " ")
            + (tables.isBlank() ? "" : "검사 대상: " + tables + ". ")
            + (adjustments.isBlank() ? "" : "연결된 구간 보정: " + adjustments + ". ")
            + "검사 묶음 " + budget.part + "번 · 완료한 대표 입력 " + probe.scenarios + "건 · 전체 방문 상태 " + budget.visits + "개. "
            + (budget.stop.isEmpty() ? "" : budget.stop + ". ")
            + "이어서 검사한 횟수 " + budget.continuations + "회 · 현재 구간 " + (System.nanoTime()-budget.partStarted)/1_000_000L + "ms, 전체 " + (System.nanoTime()-budget.started)/1_000_000L + "ms. "
            + "입력 내용은 유지됩니다. 재시도 후에도 중단되면 이 메시지를 관리자에게 전달해 주세요. "
            + "개별 항 검사만으로 최종 전체 검증을 생략하지 않으며, 미검증 가격식은 등록하지 않습니다.", target));
  }

  private static final class Budget {
    long visits;
    final long started = System.nanoTime();
    long partStarted, partVisits;
    int part, continuations, parts;
    // Only transition after a complete leaf has been priced. The DFS stack,
    // totals, witnesses and the global deadline remain owned by this request.
    void completedLeaf() {
      if (partVisits < 250_000 && System.nanoTime()-partStarted < 20_000_000_000L) return;
      if (expired()) return;
      continuations++;
      partStarted = System.nanoTime();
      partVisits = 0;
    }
    String stop = "";
    void beginPart() {
      part++;
      ValidationProgress.update(part<=parts?"가격항·표 경계 검사":"동시 적용·최종 합계 검사",visits,part,parts);
      partStarted = System.nanoTime();
      partVisits = 0;
    }

    final Set<String> branchWitnesses = new HashSet<>();
    final Set<String> pathWitnesses = new HashSet<>();
    boolean expired() {
      long now = System.nanoTime();
      if (Thread.currentThread().isInterrupted()) stop = "검사 요청 중단";
      else if (now-started >= 120_000_000_000L) stop = "가격 검사 전체 120초 초과";
      else if (now-partStarted >= 45_000_000_000L) stop = "현재 검사 구간 45초 초과";
      return !stop.isEmpty();
    }
    boolean next() {
      visits++;
      partVisits++;
      if ((visits & 1023)==0) ValidationProgress.update(part<=parts?"가격항·표 경계 검사":"동시 적용·최종 합계 검사",visits,part,parts);
      if (partVisits > MAX_PRICE_VISITS) stop = "현재 검사 구간 100만 상태 초과";
      if (visits > 4L * MAX_PRICE_VISITS) stop = "전체 400만 상태 초과";
      return !expired();
    }
  }

  /** An unused selectable price-impact group is an advisory, not an invented charge.
   * Controls such as 'add drawer' can affect a priced downstream quantity indirectly. */
  private static List<Issue> unusedChoices(Process process, List<PricingGroup> groups, Definition definition) {
    Set<String> referenced = new LinkedHashSet<>();
    collectReferences(definition == null ? List.of() : list(definition.terms()), referenced);
    List<Issue> issues = new ArrayList<>();
    for (PricingGroup group : groups) {
      if (group.control() != Control.RADIO && group.control() != Control.CHECKBOX) continue;
      Set<String> downstream = new LinkedHashSet<>(Set.of(group.groupKey()));
      boolean changed;
      do {
        changed = false;
        for (Rule rule : list(process.rules())) if (list(rule.conditions()).stream().anyMatch(c -> downstream.contains(c.groupKey())))
          for (Action action : list(rule.actions())) if (downstream.add(action.targetKey())) changed = true;
      } while (changed);
      if (downstream.stream().anyMatch(referenced::contains)) continue;
      issues.add(new Issue("WARNING", "PRICE_CHOICE_GROUP_UNUSED", group.label(),
          "‘" + group.label() + "’은 가격영향 그룹이지만 이 선택이나 연결된 뒤 질문을 사용하는 가격 항·적용 조건이 없습니다. 별도 추가금이 필요하다면 옵션별 금액 또는 가격표를 등록하세요. 추가금이 없는 설정인지도 확인해 주세요. 이 안내만으로 금액을 자동 생성하지 않습니다.",
          "groups." + group.groupKey()));
    }
    return issues;
  }

  private static void collectReferences(List<Term> terms, Set<String> keys) {
    for (Term term : terms) {
      if (term == null) continue;
      keys.add(term.groupKey());
      for (Condition c : list(term.conditions())) if (c != null) keys.add(c.groupKey());
      for (PriceAdjustment a : list(term.adjustments())) if (a != null) keys.add(a.groupKey());
      if (term.optionTarget() != null) keys.add(term.optionTarget().groupKey());
      if (term.optionPricing() != null) keys.add(term.optionPricing().groupKey());
      collectReferences(list(term.branches()), keys);
    }
  }

  // Never let a display cap turn a failed final validation into success.
  private static boolean hasRoom(List<Issue> issues) {
    if (issues.size() < 100) return true;
    if (issues.stream().noneMatch(i -> "PRICE_ISSUE_LIMIT".equals(i.code())))
      issues.add(new Issue("ERROR", "PRICE_ISSUE_LIMIT", "가격 검증", "추가 오류가 있습니다. 표시된 항목을 수정한 후 전체 검사를 다시 진행해 주세요."));
    return false;
  }

  private static void add(List<Issue> issues, String code, String location, String message) {
    Issue issue = new Issue("ERROR", code, location, message);
    if (hasRoom(issues) && !issues.contains(issue)) issues.add(issue);
  }

  private static final class Probe {
    final Process process;
    final List<PricingGroup> groups;
    final Definition definition;
    final List<Issue> issues;
    final List<Condition> pricePredicates = new ArrayList<>();
    final Process priceBoundaries;
    final Set<String> multipliedFields = new HashSet<>();
    final Set<String> hitTerms = new HashSet<>();
    final Map<String, Issue> advisories = new LinkedHashMap<>();
    final Set<String> rangeIssues = new HashSet<>();
    final Set<String> moneyIssues;
    final RuleIndex plan;
    final Map<String, Scope> scopes = new LinkedHashMap<>();
    private record Scope(Question question, String key, String label, List<Term> terms) {}
    long visits, scenarios;
    boolean finalTotal;
    BigDecimal minimumTotal;
    Map<String,Answer> minimumAnswers = Map.of();
    BigDecimal maximumTotal = BigDecimal.ZERO;
    String limitDetail = "";
    final Budget budget;
    boolean exhaustive = true;

    Probe(Process process, List<PricingGroup> groups, Definition definition, List<Issue> issues, Budget budget, Set<String> moneyIssues) {
      this.process = process;
      this.groups = groups;
      this.definition = definition;
      this.issues = issues;
      this.budget = budget;
      this.moneyIssues = moneyIssues;
      this.plan = new RuleIndex(process);
      // A checkbox multiplier requires a mapping for every selected option. Predicate
      // equivalence alone can otherwise merge [mapped] with [mapped, unmapped] and miss
      // a gap when the consuming PRICE applies only to the mapped option's branch.
      Map<String, Term> byKey = definition.terms().stream()
          .collect(Collectors.toMap(Term::key, term -> term));
      Set<String> checkboxFactors = new LinkedHashSet<>();
      for (Term consumer : definition.terms()) for (MultiplierLink link : list(consumer.multipliers()))
        if (ProductPricingEngine.aggregation(link) != MultiplierAggregation.EXACT_ONE)
          for (String key : list(link.termKeys())) checkboxFactors.add(byKey.get(key).groupKey());
      for (Question question : process.questions()) if (checkboxFactors.contains(question.key()))
        for (Choice option : list(question.choices())) pricePredicates.add(new Condition(question.key(),
            null, Operator.EQ, List.of(option.key()), null, null, null, false, false));
      for (Question q : process.questions()) if (ProductStudioArithmetic.numeric(q))
        for (Choice c : q.choices()) pricePredicates.add(new Condition(q.key(), null, Operator.EQ,
            List.of(c.key()), null, null, null, false, false));
      for (Term term : definition.terms()) {
        for (PriceAdjustment a : list(term.adjustments())) if (a.values().stream().anyMatch(AdjustmentValue::useInput) || a.above().useInput()) multipliedFields.add(a.groupKey()+":"+a.axis().fieldKey());
        pricePredicates.addAll(list(term.conditions()));
        for (PriceAdjustment adjustment : list(term.adjustments())) {
          axis(adjustment.groupKey(), adjustment.axis());
          pricePredicates.add(numeric(adjustment.groupKey(), adjustment.axis().fieldKey(), Operator.PRESENT, null));
          pricePredicates.add(numeric(adjustment.groupKey(), adjustment.axis().fieldKey(), Operator.GE, BigDecimal.ZERO));
        }
        if (term.optionPricing() != null) {
          OptionRangePricing pricing = term.optionPricing();
          axis(pricing.groupKey(), pricing.axis());
          pricePredicates.add(numeric(pricing.groupKey(), pricing.axis().fieldKey(), Operator.PRESENT, null));
          pricePredicates.add(numeric(pricing.groupKey(), pricing.axis().fieldKey(), Operator.GE, BigDecimal.ZERO));
        }
        String scopeGroup = term.optionTarget() == null ? term.groupKey() : term.optionTarget().groupKey();
        Question source = process.questions().stream().filter(q -> q.key().equals(scopeGroup))
            .findFirst().orElseThrow();
        List<String> scopeKeys = term.optionTarget() != null ? List.of(term.optionTarget().choiceKey()) : choice(source.control())
            ? (list(term.choiceKeys()).isEmpty() ? source.choices().stream().map(Choice::key).toList() : term.choiceKeys())
            : list(term.fieldKeys());
        // A factor is not an additive price. Its required/mutually exclusive coverage is
        // checked at each consuming link by calculateValidated, while all factor predicates
        // below still partition the process domain and its consumed paths enter hitTerms.
        for (String scopeKey : ProductPricingEngine.role(term) == TermRole.PRICE ? scopeKeys : List.<String>of()) {
          String name = choice(source.control())
              ? source.choices().stream().filter(c -> c.key().equals(scopeKey)).map(c -> c.labels().customer()).findFirst().orElse(scopeKey)
              : source.fields().stream().filter(f -> f.key().equals(scopeKey)).map(f -> f.labels().customer()).findFirst().orElse(scopeKey);
          scopes.computeIfAbsent(source.key() + ":" + scopeKey,
              k -> new Scope(source, scopeKey, label(source) + " · " + name, new ArrayList<>())).terms().add(term);
        }
        // Optional choices still have two meaningful states: absent and selected. With an empty
        // choice filter every non-empty selection has the same price, but none is equivalent to
        // the unanswered state because a fixed choice term applies only after a selection.
        if (choice(source.control())) pricePredicates.add(new Condition(term.groupKey(), null,
            Operator.PRESENT, List.of(), null, null, null, false, false));
        if (!list(term.choiceKeys()).isEmpty()) pricePredicates.add(new Condition(term.groupKey(),
            null, Operator.EQ, term.choiceKeys(), null, null, null, false, false));
        if (term.type() != TermType.FIXED) for (String field : list(term.fieldKeys())) {
          pricePredicates.add(numeric(term.groupKey(), field, Operator.PRESENT, null));
          pricePredicates.add(numeric(term.groupKey(), field, Operator.GE, BigDecimal.ZERO));
          if (term.type() == TermType.MULTIPLY) multipliedFields.add(term.groupKey() + ":" + field);
        }
        if (term.type() == TermType.MATRIX_1D || term.type() == TermType.MATRIX_2D) {
          matrixAxis(term, term.xAxis(), false);
          if (term.type() == TermType.MATRIX_2D) matrixAxis(term, term.yAxis(), true);
        }
      }
      // A calculated choice is a radio, so a threshold on its virtual field
      // cannot partition the numeric source until it is projected back.
      Set<Condition> linked = new LinkedHashSet<>();
      for (Condition c : pricePredicates) {
        if (!ProductStudioArithmetic.VALUE.equals(c.fieldKey()) || c.lower()==null) continue;
        if (c.operator()==Operator.GE && c.lower().signum()==0) continue;
        for (Question q : process.questions()) if (q.key().equals(c.groupKey()) && ProductStudioArithmetic.numeric(q))
          for (Choice choice : q.choices()) {
            var expr = choice.numericValue().expression();
            var refs = ProductStudioArithmetic.references(expr);
            if (refs.isEmpty()) continue;
            if (expr.size()==1) {
              var t=refs.get(0);
              linked.add(new Condition(t.groupKey(),t.fieldKey(),c.operator(),c.choiceKeys(),c.text(),
                  c.lower(),c.upper(),c.lowerInclusive(),c.upperInclusive()));
            } else for (var t:refs) exactFields.add(t.groupKey()+":"+t.fieldKey());
          }
      }
      pricePredicates.addAll(linked);
      priceBoundaries = withPredicates(pricePredicates);
    }

    // The extrema of signed totals can lie between two thresholds. A field that
    // changes a discount through a rate or linked multiplier cannot be collapsed
    // into the same predicate class as its neighbours when other terms also vary.
    final Set<String> exactFields = new LinkedHashSet<>();
    boolean unresolvedCoupling, exactDerived;
    void protectDerived(ProductPricingValidationPlan.Bound bound) {
      if (!bound.unsafeIntermediate() && bound.total().compareTo(ProductPricingEngine.MAX_MONEY)<=0
          && bound.discountLimit().signum()==0) return;
      exactDerived=true;
      for (Question q : process.questions()) if (ProductStudioArithmetic.numeric(q)
          && multipliedFields.contains(q.key()+":"+ProductStudioArithmetic.VALUE))
        for (Choice option:q.choices()) for (var ref:ProductStudioArithmetic.references(option.numericValue().expression()))
          exactFields.add(ref.groupKey()+":"+ref.fieldKey());
    }
    void inspectVariableDiscounts() {
      Map<String,Term> index = definition.terms().stream().collect(Collectors.toMap(Term::key,t->t));
      Set<String> variableDiscounts = new LinkedHashSet<>();
      Map<String,Integer> consumers = new HashMap<>();
      Set<String> internalRates = new HashSet<>();
      for (Term root : definition.terms()) {
        if (ProductPricingEngine.role(root)!=TermRole.PRICE) continue;
        boolean deduct=ProductPricingValidationPlan.canDeduct(root);
        Set<String> inputs = new HashSet<>();
        Set<String> keys = new LinkedHashSet<>();
        ProductPricingValidationPlan.closure(root.key(), index, keys);
        for (String key : keys) {
          Term t = index.get(key);
          if (t.type()==TermType.MULTIPLY)
            for(String f : t.fieldKeys()) {
              String ref=t.groupKey()+":"+f;
              inputs.add(ref);
              if (t==root && deduct) internalRates.add(ref);
            }
          for (PriceAdjustment a : list(t.adjustments()))
            if(a.above().useInput() || a.values().stream().anyMatch(AdjustmentValue::useInput)) {
              String ref=a.groupKey()+":"+a.axis().fieldKey();
              inputs.add(ref);
              if(deduct) internalRates.add(ref);
            }
        }
        for (String ref : inputs) consumers.merge(ref,1,Integer::sum);
        if(deduct) variableDiscounts.addAll(inputs);
      }
      // If a field only scales one piecewise constant price, a nonnegative
      // multiplier is monotone in each cell. Its two valid endpoints suffice.
      variableDiscounts.removeIf(ref->consumers.getOrDefault(ref,0)==1 && !internalRates.contains(ref));
      for (Question q : process.questions()) if (q.control()==Control.NUMBER)
        for (Field field : list(q.fields())) {
          String ref = q.key()+":"+field.key();
          if (variableDiscounts.contains(ref) && !integerLinear(q,field,index)) exactFields.add(ref);
        }
    }

    // Only prove the single-variable, exact-integer case. Each term and the
    // total are affine inside a predicate interval, with no rounding changes.
    // Any chain, second variable, or adjustment falls back to the full grid.
    private boolean integerLinear(Question q, Field f, Map<String,Term> index) {
      if (process.questions().size()!=1 || q.fields().size()!=1 || !list(process.inputLimits()).isEmpty()
          || !whole(f.min()) || !whole(f.step()) || f.allowNegative()) return false;
      for (Term t : index.values()) {
        if (!list(t.adjustments()).isEmpty() || t.optionPricing()!=null) return false;
        if (t.type()==TermType.MULTIPLY) {
          if (!list(t.multipliers()).isEmpty() || t.rates().values().stream().anyMatch(v -> !whole(v))) return false;
        } else if (t.type()==TermType.FIXED) {
          if (!whole(t.amount()) || list(t.multipliers()).size()>1) return false;
          for (MultiplierLink link : list(t.multipliers())) {
            if (link.termKeys().size()!=1) return false;
            Term source = index.get(link.termKeys().get(0));
            if (source==null || source.type()!=TermType.MULTIPLY) return false;
          }
        } else return false;
      }
      return true;
    }

    private boolean whole(BigDecimal n) { return n==null || n.stripTrailingZeros().scale()<=0; }

    private void matrixAxis(Term term, Axis axis, boolean rowAxis) {
      String group = axis.sourceGroup(term.groupKey());
      String field = axis.sourceField();
      if (axis.zeroThrough() != null)
        pricePredicates.add(numeric(group, field, Operator.LE, axis.zeroThrough()));
      // The outside edge must remain observable even when its price equals its neighbour.
      // Internal boundaries matter only if crossing them changes some cell on the other axis.
      int direction = ProductPricingEngine.lowerAxis(axis) ? -1 : 1;
      for (int i = 0; i < axis.headers().size(); i++) {
        int adjacent = i + direction;
        if (adjacent >= 0 && adjacent < axis.headers().size()
            && equalSlices(term.values(), rowAxis, i, adjacent)) continue;
        Operator operator = Operator.valueOf(axis.operatorAt(i).name());
        pricePredicates.add(numeric(group, field, operator, axis.headers().get(i)));
      }
    }

    private static boolean equalSlices(List<List<BigDecimal>> values, boolean rows, int i, int j) {
      if (rows) {
        for (int col = 0; col < values.get(i).size(); col++)
          if (values.get(i).get(col).compareTo(values.get(j).get(col)) != 0) return false;
      } else {
        for (List<BigDecimal> row : values)
          if (row.get(i).compareTo(row.get(j)) != 0) return false;
      }
      return true;
    }

    private void axis(String question, Axis axis) {
      if (axis == null) return;
      for (int i = 0; i < list(axis.headers()).size(); i++) {
        Operator operator = Operator.valueOf(axis.operatorAt(i).name());
        pricePredicates.add(numeric(axis.sourceGroup(question), axis.sourceField(), operator, axis.headers().get(i)));
      }
    }

    void walk(int index, Map<String, Answer> submitted) {
      List<Issue> schema = ProductStudioEngine.structure(process);
      if (!schema.isEmpty()) {
        issues.addAll(schema);
        exhaustive = false;
        limitDetail = "검증 묶음의 질문 구조를 확인해 주세요.";
        return;
      }
      walk(index, submitted, new Evaluation(List.of(), Map.of(), List.of(), true));
      if (budget.expired()) exhaustive = false;
    }

    private record SampleKey(Question question, boolean required, List<String> allowed) {}
    private final Map<SampleKey,List<Answer>> samplesByState = new HashMap<>();
    private int cachedAnswers;

    private void walk(int index, Map<String, Answer> submitted, Evaluation before) {
      visits++;
      if (!budget.next()) {
        exhaustive = false;
        limitDetail = "앞선 질문과 표 기준 조합에서 검사한 상태 " + (budget.visits - 1) + "개입니다.";
        return;
      }
      if (index == process.questions().size()) {
        check(submitted, before);
        budget.completedLeaf();
        return;
      }
      Evaluation evaluation = ProductStudioEngine.appendIndexed(process, submitted, before, plan);
      QuestionState state = evaluation.questions().get(index);
      Question q = state.question();
      if (!state.visible() || q.fixed()) {
        if (q.fixed() && !state.errors().isEmpty()) add(issues, "PRICE_FIXED_INPUT", label(q),
            "고정 사양을 평가할 수 없습니다: " + String.join(" / ", state.errors()));
        walk(index + 1, submitted, evaluation);
        return;
      }
      Set<String> hidden = evaluation.questions().stream().filter(s -> !s.visible() && !s.question().fixed())
          .map(s -> s.question().key()).collect(Collectors.toSet());
      Set<String> hiddenFields = new HashSet<>();
      for (QuestionState row : evaluation.questions()) {
        Question original = process.questions().stream()
            .filter(x -> x.key().equals(row.question().key())).findFirst().orElseThrow();
        for (Field f : list(original.fields())) if (!row.allowed().contains(f.key()))
          hiddenFields.add(original.key() + ":" + f.key());
      }
      ProductStudioConstraints.Projection projection = ProductStudioConstraints.project(process, q,
          list(q.fields()), evaluation.answers(), evaluation.answers().keySet(), true, hidden, hiddenFields);
      if (!projection.errors().isEmpty()) {
        add(issues, "PRICE_PROCESS_CONFLICT", label(q),
            String.join(" / ", projection.errors()) + " 예시: " + example(submitted));
        return;
      }
      // Only immutable inputs to samples() are reused, never a price or a path verdict.
      // Coupled sum domains must be sampled from the current path every time.
      List<Answer> answers;
      if (projection.sums().isEmpty()) {
        SampleKey key = new SampleKey(q, state.required(), state.allowed());
        answers = samplesByState.get(key);
        if (answers == null) {
          Process samplePlan=sampling(q);
          answers = ProductStudioEngine.samples(q, state.required(), state.allowed(), samplePlan, exactFields, MAX_PRICE_VISITS);
          if (!exactFields.isEmpty())
            answers=MatrixWitnesses.reduce(process,definition,q,answers,exactFields,budget::expired);
          if (samplesByState.size() < 256 && cachedAnswers + answers.size() <= 8192) {
            samplesByState.put(key, List.copyOf(answers));
            cachedAnswers += answers.size();
          }
        }
      } else {
        answers = ProductStudioConstraints.sumSamples(q, state.required(), sampling(q), projection.sums(),exactFields);
      }
      if (budget.expired()) {
        exhaustive = false;
        limitDetail = "질문 ‘" + label(q) + "’의 대표 입력 조합을 준비하는 단계에서 검사 시간 기준에 도달했습니다.";
        return;
      }
      int answerCap = projection.sums().isEmpty() && q.control()==Control.NUMBER
          ? MAX_PRICE_VISITS : MAX_SCENARIOS;
      if (answers.size() > answerCap) {
        exhaustive = false;
        limitDetail = "질문 ‘" + label(q) + "’의 입력 조합이 " + answerCap + "개를 넘습니다."
            + (list(q.fields()).stream().anyMatch(f->exactFields.contains(q.key()+":"+f.key()))
               ? " 차감 금액에 수량이 연결되어 중간값까지 확인해야 합니다. 실제 허용 범위와 간격을 확인하세요." : "");
        return;
      }
      boolean progressed = false;
      Set<String> failures = new LinkedHashSet<>();
      for (Answer answer : answers) {
        Map<String, Answer> next = new LinkedHashMap<>(submitted);
        next.put(q.key(), answer);
        if (budget.expired()) { exhaustive = false; return; }
        Evaluation branch = ProductStudioEngine.appendIndexed(process, next, before, plan);
        QuestionState tested = branch.questions().get(index);
        if (!tested.errors().isEmpty()) failures.addAll(tested.errors());
        if (tested.errors().isEmpty()) { progressed = true; walk(index + 1, next, branch); }
        if (!exhaustive) return;
      }
      if (!progressed) add(issues, "PRICE_EMPTY_DOMAIN", label(q),
          (failures.isEmpty() ? "가격 검증용 입력이 없습니다. 허용된 보기와 입력묶음·최소·최대·간격을 확인하세요." : String.join(" / ",failures))
              + " · 재현 입력 " + example(submitted));
    }

    private Process sampling(Question q) {
      if (list(q.fields()).stream().noneMatch(f -> multipliedFields.contains(q.key() + ":" + f.key())))
        return priceBoundaries;
      List<Condition> predicates = new ArrayList<>(pricePredicates);
      Process boundaries = priceBoundaries;
      // Raw quantities vary inside a predicate cell. Preserve both grid endpoints of
      // every table/condition interval, not only the global min/max: W * factor(W)
      // can peak at an interior threshold when the following interval has a lower
      // factor. q already contains the effective bounds projected from earlier answers.
      for (Field f : list(q.fields())) if (multipliedFields.contains(q.key() + ":" + f.key())) {
        for (Object endpoint : ProductStudioEngine.domain(q, f, boundaries))
          if (endpoint instanceof BigDecimal value)
            predicates.add(numeric(q.key(), f.key(), Operator.EQ, value));
      }
      return withPredicates(predicates);
    }

    private Process withPredicates(List<Condition> predicates) {
      List<InputNotice> notices = new ArrayList<>(list(process.notices()));
      int index = 0;
      for (Condition predicate : new LinkedHashSet<>(predicates)) if (!ProductStudioArithmetic.VALUE.equals(predicate.fieldKey())) notices.add(new InputNotice(
          "PRICE_PROBE_" + index++, predicate.groupKey(), predicate.fieldKey(), "price validation",
          "CONDITIONAL", List.of(predicate)));
      return new Process(process.schemaVersion(), process.questions(), process.rules(),
          process.inputLimits(), notices, process.confirmationMessage(), process.diagrams());
    }

    private void check(Map<String, Answer> answers, Evaluation completed) {
      if (completed.questions().size() != process.questions().size()) throw new IllegalStateException("가격 검증 경로 미완료");
      scenarios++;
      Calculation calculation = ProductPricingEngine.calculateEvaluated(definition, completed, finalTotal);
      if (calculation.complete() && calculation.total() != null &&
          (minimumTotal == null || minimumTotal.compareTo(calculation.total())>0)) {
        minimumTotal = calculation.total();
        minimumAnswers = new LinkedHashMap<>(answers);
      }
      if (calculation.complete() && calculation.total() != null) maximumTotal = maximumTotal.max(calculation.total());
      calculation.terms().stream().filter(TermResult::applied).map(TermResult::key).forEach(hitTerms::add);
      Set<String> explained = new HashSet<>();
      for (Issue issue : ProductPricingBranches.coverageIssues(definition, calculation.evaluation(), calculation.terms())) {
        explained.add(issue.message());
        String owner = issue.target().substring("terms.".length());
        String signature = definition.terms().stream().filter(t -> t.branchScope() != null && owner.equals(t.branchScope().ownerKey()))
            .flatMap(t -> list(t.conditions()).stream()).distinct()
            .map(c -> c.groupKey() + ":" + c + "=" + ProductStudioEngine.matches(c, answers.get(c.groupKey())))
            .collect(Collectors.joining("|"));
        if (budget.branchWitnesses.add(issue.code() + ":" + issue.target() + ":" + signature) && hasRoom(issues))
          issues.add(new Issue(issue.severity(), issue.code(), issue.location(), issue.message() + " 재현 입력: " + example(answers), issue.target()));
      }
      boolean diagnosedMoney = false;
      if (calculation.errors().stream().anyMatch(ProductPricingMoneyDiagnostics::monetary)) {
        List<Issue> monetary = ProductPricingMoneyDiagnostics.issues(definition, calculation);
        diagnosedMoney = !monetary.isEmpty();
        for (Issue issue : monetary) {
          // One real witness per failing term/total is enough. Continue every safety check.
          if (!finalTotal && "PRICE_TOTAL_MONEY_LIMIT".equals(issue.code())) continue;
          if (moneyIssues.add(issue.code() + ":" + issue.target()) && hasRoom(issues)) issues.add(issue);
        }
      }
      for (TermResult result : calculation.terms()) {
        if (!result.applied() || result.amount() != null || !result.explanation().startsWith("가격표 범위 밖:")) continue;
        Term term = definition.terms().stream().filter(t -> t.key().equals(result.key())).findFirst().orElseThrow();
        explained.add(term.name() + ": " + result.explanation());
        rangeIssue(term, term.xAxis(), "x", calculation.evaluation());
        if (term.yAxis() != null) rangeIssue(term, term.yAxis(), "y", calculation.evaluation());
      }
      if (!calculation.complete()) {
        for (String error : calculation.errors()) {
          if (explained.contains(error) || diagnosedMoney && ProductPricingMoneyDiagnostics.monetary(error)) continue;
          String code = error.startsWith("조건별 계산 누락:") ? "PRICE_BRANCH_GAP" : error.startsWith("조건별 계산 중복:") ? "PRICE_BRANCH_OVERLAP"
              : error.startsWith("가격표 중복:") ? "PRICE_TABLE_OVERLAP" : error.startsWith("가격표 범위 누락:") ? "PRICE_TABLE_GAP" : "PRICE_PATH";
          String signature = code.equals("PRICE_TABLE_OVERLAP") && error.contains("같은 입력(")
              ? error.substring(0, error.indexOf("같은 입력(")) : error;
          // Keep one witness for the same dependency failure rather than filling
          // the issue limit with the same missing factor at every size boundary.
          if (!budget.pathWitnesses.add(code + ":" + signature)) continue;
          Term source = definition.terms().stream().filter(t -> error.startsWith(t.name() + ": ")).findFirst().orElse(null);
          if (source == null) add(issues, code, "가격계산", error + " 예시: " + example(answers));
          else if (hasRoom(issues)) issues.add(new Issue("ERROR", code, source.name(), error + " 예시: " + example(answers),
              "terms." + (source.branchScope() == null ? source.key() : source.branchScope().ownerKey())));
        }
      } else checkScopes(calculation);
    }

    private void rangeIssue(Term term, Axis axis, String key, Evaluation evaluation) {
      if (axis == null || axis.usesEdgeOutside()) return;
      Answer answer = evaluation.answers().get(axis.sourceGroup(term.groupKey()));
      Object raw = answer == null ? null : map(answer.fields()).get(axis.sourceField());
      BigDecimal value = raw == null ? null : ProductStudioEngine.number(raw);
      if (value == null) return;
      try { ProductPricingEngine.index(axis, value); return; } catch (IllegalArgumentException outside) { /* Explain domain mismatch once per axis. */ }
      String signature = term.key() + ":" + key;
      if (!rangeIssues.add(signature)) return;
      QuestionState state = evaluation.questions().stream().filter(s -> s.question().key().equals(axis.sourceGroup(term.groupKey()))).findFirst().orElseThrow();
      Field field = ProductStudioArithmetic.numeric(state.question()) ? ProductStudioArithmetic.valueField(process,state.question()) : ProductPricingEngine.pricingFields(state.question()).stream().filter(f -> f.key().equals(axis.sourceField())).findFirst().orElseThrow();
      boolean lower = ProductPricingEngine.lowerAxis(axis);
      int at = lower ? 0 : axis.headers().size() - 1;
      String boundary = axis.headers().get(at).toPlainString();
      String comparison = switch (axis.operatorAt(at)) { case LE -> "이하"; case LT -> "미만"; case GE -> "이상"; case GT -> "초과"; };
      BigDecimal limit = lower ? field.min() : field.max();
      String limitName = lower ? "최소" : "최대";
      String message = "현재 가격표는 " + boundary + " " + comparison + "까지 계산하지만, 프로세스에서 표 밖 입력을 허용하는 경로가 있습니다. "
          + "해당 경로의 " + limitName + " 입력값: " + (limit == null ? "미설정" : limit.toPlainString())
          + ". 엑셀에 큰 값이 추가된 것이 아닙니다. ‘표 밖 입력 처리’에서 끝 기준 가격을 적용할지 선택하거나, 가격표 기준을 추가하세요. "
          + "실제 주문 크기를 제한하려면 프로세스의 해당 숫자 입력 범위를 수정하세요. 조건별 제한도 최종 검사에 반영됩니다.";
      issues.add(new Issue("ERROR", "PRICE_AXIS_RANGE", term.name() + " · " + key.toUpperCase(Locale.ROOT) + "축 · " + field.labels().customer(),
          message, "terms." + term.key() + "." + key + "Axis.outsidePolicy"));
    }

    // Independent PRICE terms are additive by design. FACTOR terms are excluded here;
    // a missing or ambiguous required factor is already a hard error from calculateValidated.
    // Preserve advisory-only behavior for intentional price surcharges and free branches.
    private void checkScopes(Calculation calculation) {
      Evaluation evaluation = calculation.evaluation();
      Map<String, QuestionState> states = evaluation.questions().stream().collect(Collectors.toMap(s -> s.question().key(), s -> s));
      Set<String> applied = calculation.terms().stream().filter(TermResult::applied).map(TermResult::key).collect(Collectors.toSet());
      for (Map.Entry<String, Scope> entry : scopes.entrySet()) {
        Scope scope = entry.getValue(); Question q = scope.question();
        QuestionState state = states.get(q.key()); Answer answer = evaluation.answers().get(q.key());
        if (state == null || !state.visible() && !q.fixed() || answer == null || !state.allowed().contains(scope.key())) continue;
        if (choice(q.control()) ? !list(answer.choices()).contains(scope.key()) : !map(answer.fields()).containsKey(scope.key())) continue;
        List<Term> active = scope.terms().stream().filter(t -> applied.contains(t.key())).toList();
        String code = active.isEmpty() ? "PRICE_CONDITION_GAP" : active.size() > 1 ? "PRICE_ADDITIVE_OVERLAP" : null;
        if (code == null) continue;
        String signature = code + ":" + entry.getKey() + ":" + active.stream().map(Term::key).collect(Collectors.joining(","));
        if (advisories.containsKey(signature) || advisories.size() >= 50) continue;
        List<Term> candidates=new ArrayList<>(scope.terms());
        String names = (active.isEmpty() ? scope.terms() : active).stream().map(t->"["+scope.label()+" 내 "+(candidates.indexOf(t)+1)+"번째] "+t.name()).collect(Collectors.joining(" / "));
        String message = active.isEmpty()
            ? "이 입력에서는 연결한 가격 항이 모두 제외됩니다: " + names + ". 가격계산식에서 위 항의 적용 조건과 아래 재현 입력을 비교해 누락된 구간을 연결하세요. 기본금에 포함되면 추가할 필요가 없습니다. 예: 600 이하 다음을 602 이상으로 만들면 601이 빠집니다. 의도한 무료 분기는 0원 항으로 명시할 수 있습니다."
            : "같은 입력에 " + active.size() + "개 항이 동시에 적용되어 모두 더해집니다: " + names
                + ". 구간별 대체 가격이면 경계·선택 조건을 겹치지 않게 수정하세요. 예: 600 이하 / 600 이상은 600에서 중복됩니다. 기본금+추가금이면 정상입니다. 0원 항은 다른 항의 금액을 취소하지 않습니다. 무료 대체 조건을 원하면 하나의 조건별 계산 안에서 분리하세요.";
        if(active.size()>1) {
          Set<String> activeKeys=active.stream().map(Term::key).collect(Collectors.toSet());
          List<TermResult> addends=calculation.terms().stream().filter(t -> activeKeys.contains(t.key()) && t.amount()!=null).toList();
          message += " 이 재현 입력의 항별 금액: " + addends.stream().map(t -> t.name()+" "+t.amount().toPlainString()+"원").collect(Collectors.joining(" + "))
              + " = " + addends.stream().map(TermResult::amount).reduce(BigDecimal.ZERO,BigDecimal::add).toPlainString()+"원.";
        }
        advisories.put(signature, new Issue("WARNING", code, scope.label(), message + " 실제 재현 입력: " + example(evaluation.answers())));
      }
    }

    private String example(Map<String, Answer> answers) {
      List<String> pieces = new ArrayList<>();
      for (Question q : process.questions()) {
        Answer answer = answers.get(q.key());
        if (answer == null || blank(answer)) continue;
        String value = choice(q.control()) ? list(answer.choices()).stream().map(key ->
            list(q.choices()).stream().filter(c -> c.key().equals(key))
                .map(c -> c.labels().customer()).findFirst().orElse(key)).collect(Collectors.joining(" + "))
            : list(q.fields()).stream().filter(f -> map(answer.fields()).containsKey(f.key()))
                .map(f -> f.labels().customer() + "=" + map(answer.fields()).get(f.key()))
                .collect(Collectors.joining(" / "));
        pieces.add(label(q) + ": " + value);
      }
      String example = String.join("; ", pieces);
      return example.length() > 800 ? example.substring(0, 800) + "…" : example;
    }
  }

  private static Condition numeric(String question, String field, Operator operator,
      BigDecimal boundary) {
    return new Condition(question, field, operator, List.of(), null, boundary, null, false, false);
  }
}
