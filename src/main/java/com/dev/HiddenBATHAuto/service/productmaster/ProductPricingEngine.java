package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/** Pure engine. Prices use the same evaluated, branch-filtered answers as the customer process. */
public final class ProductPricingEngine {
  private ProductPricingEngine() {}
  public static final BigDecimal MAX_MONEY = new BigDecimal("9999999999999.99");
  public static final int MAX_TERMS = 100, MAX_AXIS = 200, MAX_CELLS = 20000;

  public static TermRole role(Term term) { return ProductPricingGraph.role(term); }
  public static MultiplierAggregation aggregation(MultiplierLink link) {
    return ProductPricingGraph.aggregation(link);
  }

  public static String bundleKey(Field field) {
    return text(field.bundleKey()).isBlank() ? field.key() : field.bundleKey();
  }

  public static List<PricingGroup> groups(Process process, Set<Long> impactGroups) {
    List<PricingGroup> result = new ArrayList<>();
    for (Question q : list(process.questions())) {
      if (!impactGroups.contains(q.groupId())) continue;
      Map<String, List<Field>> grouped = new LinkedHashMap<>();
      if (q.control() == Control.NUMBER || ProductStudioArithmetic.numeric(q)) for (Field f : ProductStudioArithmetic.numeric(q) ? List.of(ProductStudioArithmetic.valueField(process,q)) : list(q.fields()))
        grouped.computeIfAbsent(bundleKey(f), k -> new ArrayList<>()).add(f);
      List<Bundle> bundles = grouped.entrySet().stream().map(e -> new Bundle(e.getKey(),
          e.getValue().stream().map(f -> f.labels().customer()).collect(Collectors.joining(" / ")),
          List.copyOf(e.getValue()))).toList();
      result.add(new PricingGroup(q.groupId(), q.key(), label(q), ProductStudioArithmetic.numeric(q) ? Control.NUMBER : q.control(), bundles,
          List.copyOf(list(q.choices()))));
    }
    return List.copyOf(result);
  }

  public static List<Field> pricingFields(Question q) {
    return ProductStudioArithmetic.numeric(q) ? List.of(ProductStudioArithmetic.valueField()) : list(q.fields());
  }

  /** Numeric inputs may price their own term, an option range, or a conditional term. */
  public static Set<String> numericFieldReferences(Term term, String groupKey) {
    Set<String> fields = new LinkedHashSet<>();
    if (term == null) return fields;
    for (Term branch : list(term.branches())) fields.addAll(numericFieldReferences(branch, groupKey));
    if (Objects.equals(groupKey, term.groupKey())) fields.addAll(list(term.fieldKeys()));
    for (Axis axis : new Axis[]{term.xAxis(), term.yAxis()})
      if (axis != null && axis.linked() && Objects.equals(groupKey, axis.sourceGroup(term.groupKey()))) fields.add(axis.sourceField());
    OptionRangePricing range = term.optionPricing();
    if (range != null && Objects.equals(groupKey, range.groupKey()) && range.axis() != null)
      fields.add(range.axis().fieldKey());
    for (PriceAdjustment adjustment : list(term.adjustments()))
      if (adjustment != null && Objects.equals(groupKey, adjustment.groupKey()) && adjustment.axis() != null)
        fields.add(adjustment.axis().fieldKey());
    for (Condition condition : list(term.conditions()))
      if (condition != null && Objects.equals(groupKey, condition.groupKey())) fields.add(condition.fieldKey());
    fields.removeIf(key -> text(key).isBlank());
    return fields;
  }

  /** Publication requirement, separate from evaluation so existing registered prices stay readable. */
  public static List<Issue> participationIssues(List<PricingGroup> groups, Definition definition, boolean draft) {
    List<Issue> issues = new ArrayList<>();
    for (PricingGroup group : groups) {
      if (group.control() != Control.NUMBER) continue;
      List<Field> fields = group.bundles().stream().flatMap(bundle -> bundle.fields().stream()).toList();
      Set<String> referenced = new HashSet<>();
      for (Term term : list(definition == null ? null : definition.terms()))
        referenced.addAll(numericFieldReferences(term, group.groupKey()));
      referenced.addAll(expressionReferences(groups, definition, group.groupKey()));
      if (fields.stream().anyMatch(field -> referenced.contains(field.key()))) continue;
      String names = fields.stream().map(field -> field.labels().customer()).collect(Collectors.joining(" / "));
      issues.add(new Issue(draft ? "WARNING" : "ERROR", "PRICE_NUMERIC_GROUP_UNUSED", group.label(),
          group.label() + ": 가격영향이 켜진 숫자 그룹의 입력 " + fields.size() + "개"
              + (names.isBlank() ? "" : " (" + names + ")") + " 중 최소 1개를 가격계산식에 연결해야 저장할 수 있습니다. "
              + "가격 항의 입력, 숫자 범위별 옵션 금액의 기준, 또는 항의 숫자 적용 조건으로 연결해 주세요. "
              + "다른 숫자 그룹의 항에 조건별 가격표를 여러 개 등록해도 이 그룹의 입력이 자동 연결되지는 않습니다. "
              + "일반용·심리스용 입력 그룹을 나눴다면 각 입력 그룹에 별도 가격 항을 등록해야 합니다. "
              + "모든 입력이나 모든 묶음을 사용할 필요는 없습니다. 예: W·H 묶음 + D에서 W·H 2차원 항 하나 또는 D 1차원 항 하나도 가능합니다."
              + (draft ? " 현재 항은 반영할 수 있으며, 남은 그룹은 최종 저장 전에 연결하세요." : ""), "groups." + group.groupKey()));
    }
    return List.copyOf(issues);
  }

  private static Set<String> expressionReferences(List<PricingGroup> groups, Definition definition, String source) {
    Set<String> result = new HashSet<>();
    for (PricingGroup group : groups) if(list(group.choices()).stream().anyMatch(c -> c.numericValue()!=null)
        && list(definition == null ? null : definition.terms()).stream().anyMatch(t -> !numericFieldReferences(t, group.groupKey()).isEmpty()))
      for (Choice choice : group.choices()) if(choice.numericValue()!=null)
        ProductStudioArithmetic.references(choice.numericValue().expression()).stream().filter(t -> source.equals(t.groupKey()))
            .forEach(t -> result.add(t.fieldKey()));
    return result;
  }

  /** New checkbox relations are forbidden; immutable previously saved calculations remain usable. */
  public static List<String> newRelationErrors(Process process, Definition next, Definition previous) {
    Set<String> checkboxes = process.questions().stream().filter(q -> q.control()==Control.CHECKBOX).map(Question::key).collect(Collectors.toSet());
    List<Term> old = list(previous==null?null:previous.terms());
    List<String> errors = new ArrayList<>();
    for(Term term : list(next==null?null:next.terms())) {
      if(old.stream().anyMatch(t -> t.equals(term))) continue;
      if(checkboxes.contains(term.groupKey()) && (role(term)==TermRole.FACTOR || term.optionPricing()!=null
          || !list(term.branches()).isEmpty() || !list(term.adjustments()).isEmpty() || !list(term.multipliers()).isEmpty())
          || term.optionTarget()!=null && checkboxes.contains(term.optionTarget().groupKey())
          || list(term.multipliers()).stream().flatMap(link -> list(link.termKeys()).stream())
              .anyMatch(key -> list(next.terms()).stream().anyMatch(factor -> key.equals(factor.key()) && checkboxes.contains(factor.groupKey()))))
        errors.add(term.name()+": 다중선택에는 가격 연관식을 새로 등록·변경할 수 없습니다. 단일선택을 사용해 주세요.");
      errors.addAll(newRelationErrors(process, new Definition(1,"",list(term.branches()),Map.of()),
          new Definition(1,"",old.stream().filter(t -> t.key().equals(term.key())).flatMap(t -> list(t.branches()).stream()).toList(),Map.of())));
    }
    return errors;
  }

  public static Map<String, Set<String>> numericReferences(List<PricingGroup> groups, Definition definition) {
    Map<String, Set<String>> result = new LinkedHashMap<>();
    for (PricingGroup group : groups) if (group.control() == Control.NUMBER) {
      Set<String> fields = new LinkedHashSet<>();
      for (Term term : list(definition == null ? null : definition.terms())) fields.addAll(numericFieldReferences(term, group.groupKey()));
      fields.addAll(expressionReferences(groups, definition, group.groupKey()));
      result.put(group.groupKey(), Set.copyOf(fields));
    }
    return result;
  }

  /** Group-level references are not enough when an ALLOW rule switches input bundles. */
  public static Issue numericPathIssue(QuestionState state, Set<String> referenced) {
    if (state == null || referenced == null || referenced.isEmpty() || !state.visible()
        || state.question().fixed() || state.question().control() != Control.NUMBER || !state.errors().isEmpty()) return null;
    List<Field> shown = state.question().fields().stream().filter(f -> state.allowed().contains(f.key())).toList();
    if (shown.isEmpty() || shown.stream().anyMatch(f -> referenced.contains(f.key()))) return null;
    return new Issue("ERROR", "PRICE_NUMERIC_PATH_UNUSED", label(state.question()),
        "‘" + label(state.question()) + "’의 현재 경로에 표시된 숫자 입력("
            + shown.stream().map(f -> f.labels().customer()).collect(Collectors.joining(" / "))
            + ")에 연결된 가격계산이 없습니다. 같은 그룹의 다른 입력묶음이나 다른 숫자 그룹에 등록한 조건별 가격표가 이 입력을 자동으로 계산하지 않습니다. "
            + "이 경로의 입력묶음에 맞는 항을 등록하거나 프로세스가 실제로 사용하는 공통 입력으로 연결을 맞추세요. 무료 경로라면 해당 입력에 0원 계산을 명시하세요.",
        "groups." + state.question().key());
  }

  /** Saved/actual prices must not report a partial sum as a complete quote. */
  public static Calculation checkInputBindings(Calculation calculation, List<PricingGroup> groups, Definition definition) {
    List<String> errors = new ArrayList<>(calculation.errors());
    participationIssues(groups, definition, false).stream().map(Issue::message).forEach(errors::add);
    Map<String, Set<String>> references = numericReferences(groups, definition);
    for (QuestionState state : calculation.evaluation() == null ? List.<QuestionState>of() : calculation.evaluation().questions()) {
      Issue issue = numericPathIssue(state, references.get(state.question().key()));
      if (issue != null) errors.add(issue.message());
    }
    errors = new ArrayList<>(new LinkedHashSet<>(errors));
    if (errors.equals(calculation.errors())) return calculation;
    return new Calculation(null, false, List.copyOf(errors), calculation.terms(), calculation.evaluation());
  }

  public static List<String> validate(Process process, List<PricingGroup> groups, Definition definition) {
    List<String> errors = new ArrayList<>();
    try { definition = ProductPricingBranches.expand(definition); }
    catch (IllegalArgumentException ex) { return List.of(ex.getMessage()); }
    if (definition == null || definition.schemaVersion() != 1) return List.of("버전 1 가격계산식이 필요합니다.");
    if (list(definition.terms()).isEmpty() || list(definition.terms()).size() > MAX_TERMS)
      return List.of("가격 항을 1~100개 등록해 주세요.");
    Map<String, PricingGroup> byGroup = groups.stream().collect(Collectors.toMap(PricingGroup::groupKey, x -> x));
    Map<String, Question> questions = process.questions().stream().collect(Collectors.toMap(Question::key, x -> x));
    Set<String> seen = new HashSet<>();
    for (Term term : definition.terms()) {
      String at = term == null ? "항" : text(term.name());
      try {
        require(term != null, "빈 항이 있습니다.");
        require(term.key() != null && term.key().matches("[A-Za-z0-9_-]{1,80}") && seen.add(term.key()),
            "항 식별자가 없거나 중복되었습니다.");
        require(!at.isBlank() && at.length() <= 120, "항 이름을 1~120자로 입력해 주세요.");
        require(term.type() != null, "계산 유형을 선택해 주세요.");
        PricingGroup group = byGroup.get(term.groupKey());
        require(group != null, "가격영향 그룹에 포함되지 않은 질문입니다.");

        require("ALL".equals(term.match()) || "ANY".equals(term.match()), "조건 결합은 ALL 또는 ANY입니다.");
        require(list(term.conditions()).size() <= 20, "항 조건은 최대 20개입니다.");
        for (Condition condition : list(term.conditions())) validateCondition(condition, questions);
        if (term.optionTarget() != null) {
          OptionTarget target = term.optionTarget();
          PricingGroup option = byGroup.get(target.groupKey());
          require(group.control() == Control.NUMBER && option != null && choice(option.control())
              && option.choices().stream().anyMatch(c -> c.key().equals(target.choiceKey())),
              "숫자 계산에 연결한 가격 대상 옵션이 없습니다. 옵션별 일괄 설정에서 다시 연결해 주세요.");
          require("ALL".equals(term.match()) && list(term.conditions()).stream().anyMatch(c ->
              Objects.equals(c.groupKey(), target.groupKey()) && c.operator() == Operator.EQ
                  && list(c.choiceKeys()).equals(List.of(target.choiceKey()))),
              "연결한 옵션이 선택됨 조건은 필수입니다. 해당 조건을 유지하고 조건 결합을 ‘모두 일치’로 설정하세요.");
        }
        List<String> fields = list(term.fieldKeys());
        require(new HashSet<>(fields).size() == fields.size(), "입력 필드가 중복되었습니다.");
        if (group.control() == Control.NUMBER) {
          Bundle bundle = group.bundles().stream().filter(b -> Objects.equals(b.key(), term.bundleKey()))
              .findFirst().orElseThrow(() -> new IllegalArgumentException("숫자 입력묶음을 선택해 주세요."));
          Set<String> expected = bundle.fields().stream().map(Field::key).collect(Collectors.toSet());
          require(!fields.isEmpty() && expected.containsAll(fields),
              "선택한 입력묶음 안에서 계산에 사용할 항목을 하나 이상 선택해 주세요.");
          require(list(term.choiceKeys()).isEmpty(), "숫자 항에 선택 보기를 지정할 수 없습니다.");
        } else {
          require(choice(group.control()), "가격 항은 숫자 입력형 또는 선택형 그룹으로 구성합니다.");
          require(term.type() == TermType.FIXED, "선택형 그룹은 고정형 가격을 사용합니다.");
          require(fields.isEmpty() && text(term.bundleKey()).isBlank(), "선택형 항에는 숫자 입력묶음을 지정할 수 없습니다.");
          Set<String> choices = group.choices().stream().map(Choice::key).collect(Collectors.toSet());
          require(choices.containsAll(list(term.choiceKeys()))
              && new HashSet<>(list(term.choiceKeys())).size() == list(term.choiceKeys()).size(),
              "항에 연결한 선택 보기가 없거나 중복되었습니다.");
        }
        validateOptionPricing(term, process, questions);
        validateAdjustments(term, questions, definition.terms());
        switch (term.type()) {
          case FIXED -> money(term.amount(), role(term) == TermRole.FACTOR ? "고정배율" : "고정금액", role(term) == TermRole.FACTOR ? 6 : 2);
          case MULTIPLY -> {
            require(group.control() == Control.NUMBER, "곱셈형은 숫자 입력묶음을 사용합니다.");
            require(map(term.rates()).keySet().equals(new HashSet<>(fields)), "모든 입력 필드에 단가를 하나씩 입력해 주세요.");
            for (String key : fields) money(term.rates().get(key), "곱셈 단가", 6);
          }
          case MATRIX_1D, MATRIX_2D -> {
            int dimensions = term.type() == TermType.MATRIX_1D ? 1 : 2;
            List<String> axisFields = new ArrayList<>(fields);
            for (Axis axis : new Axis[]{term.xAxis(), term.yAxis()}) {
              if (axis == null || !axis.linked()) continue;
              Question external = questions.get(axis.sourceGroup(term.groupKey()));
              require(dimensions == 2 && ProductStudioArithmetic.numeric(questions.get(term.groupKey()))
                  && external != null && external.control() == Control.NUMBER && !external.fixed()
                  && list(external.fields()).stream().anyMatch(f -> f.key().equals(axis.sourceField())),
                  "이 제품의 숫자 입력 질문과 필드를 다시 선택해 주세요.");
              axisFields.add(axis.fieldKey());
            }
            require(group.control() == Control.NUMBER && axisFields.size() == dimensions,
                dimensions + "차원 가격표는 같은 입력묶음에서 " + dimensions + "개 항목을 선택해 주세요.");
            validateAxis(term.xAxis(), axisFields, "X축");
            if (dimensions == 2) {
              validateAxis(term.yAxis(), axisFields, "Y축");
              require(!term.xAxis().fieldKey().equals(term.yAxis().fieldKey()), "X축과 Y축은 서로 다른 필드를 선택해 주세요.");
            } else require(term.yAxis() == null, "1차원 매트릭스에는 Y축이 없습니다.");
            int rows = dimensions == 2 ? term.yAxis().headers().size() : 1;
            int columns = term.xAxis().headers().size();
            require(rows * columns <= MAX_CELLS, "매트릭스는 최대 20,000개 금액입니다.");
            require(list(term.values()).size() == rows, "Y축 기준 수와 금액 행 수가 다릅니다.");
            for (int r=0;r<rows;r++) {
              List<BigDecimal> row=term.values().get(r);
              require(row != null && row.size() == columns, "X축 기준 수와 금액 열 수가 다르거나 빈 행이 있습니다.");
              for (int column = 0; column < row.size(); column++)
                money(row.get(column), "가격표 " + (r+1) + "행 " + (column+1) + "열 " +
                    (role(term) == TermRole.FACTOR ? "배율" : "금액"), role(term) == TermRole.FACTOR ? 6 : 2);
            }
          }
        }
      } catch (IllegalArgumentException ex) { errors.add(at + ": " + ex.getMessage()); }
    }
    errors.addAll(ProductPricingGraph.validate(definition.terms(), questions));
    return List.copyOf(errors);
  }

  private static void validateAxis(Axis axis, List<String> fields, String name) {
    require(axis != null && fields.contains(axis.fieldKey()) && axis.operator() != null, name + " 입력 필드와 이하/미만을 선택해 주세요.");
    require(!list(axis.headers()).isEmpty() && list(axis.headers()).size() <= MAX_AXIS, name + " 기준값을 1~200개 입력해 주세요.");
    require(axis.operators() == null || axis.operators().isEmpty()
        || axis.operators().size() == axis.headers().size(), name + " 기준값과 개별 이하/미만 설정 수가 다릅니다.");
    for (int i = 0; i < axis.headers().size(); i++)
      require(lowerAxis(axis) == (axis.operatorAt(i) == Threshold.GE || axis.operatorAt(i) == Threshold.GT),
          name + "의 작은 기준/큰 기준 방식을 한 축에서 섞을 수 없습니다.");
    require(axis.zeroThrough() == null || axis.zeroThrough().signum() >= 0
        && axis.zeroThrough().compareTo(axis.headers().get(0)) == 0,
        name + " 무료 구간은 첫 기준값 이하로만 지정할 수 있습니다.");
    BigDecimal previous = null;
    for (BigDecimal header : axis.headers()) {
      require(header != null && header.signum() >= 0 && header.precision() <= 24 && (long) header.precision() - header.scale() <= 24 && Math.max(0, header.scale()) <= 6,
          name + " 기준값은 0 이상의 소수 6자리 이내 숫자여야 합니다.");
      require(previous == null || header.compareTo(previous) > 0, name + " 기준값은 중복 없이 작은 값부터 입력해 주세요.");
      previous = header;
    }
  }

  private static void validateOptionPricing(Term term, Process process, Map<String, Question> questions) {
    OptionRangePricing pricing = term.optionPricing();
    if (pricing == null) return;
    Question owner = questions.get(term.groupKey()), source = questions.get(pricing.groupKey());
    require(term.type() == TermType.FIXED && owner != null && choice(owner.control())
        && !list(term.choiceKeys()).isEmpty(), "범위별 옵션 가격은 적용할 선택 옵션을 하나 이상 지정해 주세요.");
    require(source != null && source.control() == Control.NUMBER
        && process.questions().indexOf(source) < process.questions().indexOf(owner),
        "옵션보다 앞에 있는 숫자 입력 그룹을 선택해 주세요.");
    validateAxis(pricing.axis(), list(source.fields()).stream().map(Field::key).toList(), "옵션 가격 범위");
    require(!lowerAxis(pricing.axis()), "옵션 가격 범위는 각 구간의 끝값(이하/미만)을 사용합니다.");
    require(!pricing.axis().usesEdgeOutside(), "숫자 범위별 옵션 금액은 마지막 구간 금액을 사용합니다. 가격표의 끝 가격 적용 방식은 사용할 수 없습니다.");
    require(list(pricing.amounts()).size() == pricing.axis().headers().size(), "범위 수와 옵션 금액 수가 다릅니다.");
    for (int i=0;i<pricing.amounts().size();i++)
      money(pricing.amounts().get(i), (i+1)+"구간 "+(role(term) == TermRole.FACTOR ? "옵션 배율" : "옵션 금액"), role(term) == TermRole.FACTOR ? 6 : 2);
    money(pricing.aboveAmount(), role(term) == TermRole.FACTOR ? "마지막 기준을 넘는 옵션 배율" : "마지막 기준을 넘는 옵션 금액", role(term) == TermRole.FACTOR ? 6 : 2);
  }

  private static void money(BigDecimal amount, String name, int scale) {
    require(amount != null && (scale == 2 || amount.signum() >= 0) && amount.abs().compareTo(MAX_MONEY) <= 0
        && Math.max(0, amount.stripTrailingZeros().scale()) <= (amount.signum()<0 ? 0 : scale),
        name + (scale == 2 ? " 항목은 ±9,999,999,999,999원 이내의 정수로 입력하세요. 차감은 숫자 앞에 - 한 개를 붙여 주세요."
            : " 항목에는 음수를 쓸 수 없습니다. 0~9,999,999,999,999.99 범위에서 소수 6자리까지 입력하세요. 할인은 금액 항에 입력하세요."));
  }

  private static void validateAdjustments(Term term, Map<String, Question> questions, List<Term> allTerms) {
    List<PriceAdjustment> adjustments = list(term.adjustments());
    require(adjustments.isEmpty() || role(term) == TermRole.PRICE,
        "구간별 더하기·곱하기 보정은 금액 항에만 연결할 수 있습니다. 배율 항에는 원화 보정을 연결할 수 없습니다.");
    require(adjustments.size() <= 20, "구간별 보정은 항당 최대 20개입니다.");
    Set<String> keys = new HashSet<>();
    for (PriceAdjustment adjustment : adjustments) {
      require(adjustment != null, "빈 구간별 보정이 있습니다.");
      require(adjustment.key() != null && adjustment.key().matches("[A-Za-z0-9_-]{1,80}") && keys.add(adjustment.key()),
          "구간별 보정 식별자가 없거나 중복되었습니다.");
      require(!text(adjustment.name()).isBlank() && adjustment.name().length() <= 120,
          "구간별 보정 이름은 1~120자입니다.");
      if (adjustment.sameGroupOnly()) require(Objects.equals(term.groupKey(),adjustment.groupKey()) && adjustment.axis()!=null && !list(term.fieldKeys()).contains(adjustment.axis().fieldKey()) && adjustments.stream().noneMatch(other -> other != null && other != adjustment && Objects.equals(other.groupKey(),adjustment.groupKey()) && other.axis()!=null && Objects.equals(other.axis().fieldKey(),adjustment.axis().fieldKey())), "연관식은 같은 그룹에서 기본 항에 사용하지 않은 숫자만 선택하세요.");
      if (adjustment.sameGroupOnly()) {
        Set<String> visited=new HashSet<>();Deque<String> pending=new ArrayDeque<>();
        list(term.multipliers()).forEach(link->pending.addAll(list(link.termKeys())));
        while(!pending.isEmpty()) {
          String key=pending.removeFirst();if(!visited.add(key))continue;
          Term linked=allTerms.stream().filter(Objects::nonNull).filter(t->Objects.equals(t.key(),key)).findFirst().orElse(null);
          if(linked==null)continue;
          require(!Objects.equals(linked.groupKey(),adjustment.groupKey()) || !list(linked.fieldKeys()).contains(adjustment.axis().fieldKey()),"연관식에 고른 입력은 기존 배율 연결에서 이미 사용하고 있습니다.");
          list(linked.multipliers()).forEach(link->pending.addAll(list(link.termKeys())));
        }
      }
      Question source = questions.get(adjustment.groupKey());
      require(source != null && source.control() == Control.NUMBER, "구간별 보정의 숫자 입력 질문을 찾을 수 없습니다.");
      validateAxis(adjustment.axis(), list(source.fields()).stream().map(Field::key).toList(), "보정 구간");
      require(!lowerAxis(adjustment.axis()), "보정 구간은 작은 값부터 각 구간의 끝값(이하/미만)을 입력해 주세요.");
      require(!adjustment.axis().usesEdgeOutside(), "보정은 마지막 기준을 넘는 구간의 연산을 직접 설정합니다. 끝 가격 적용 방식은 사용할 수 없습니다.");
      require(list(adjustment.values()).size() == adjustment.axis().headers().size(), "보정 구간 수와 연산 수가 다릅니다.");
      for (AdjustmentValue value : adjustment.values()) validateAdjustmentValue(value);
      validateAdjustmentValue(adjustment.above());
    }
  }

  private static void validateAdjustmentValue(AdjustmentValue value) {
    require(value != null && value.operation() != null, "모든 보정 구간과 마지막 구간에 더하기 또는 곱하기를 선택해 주세요.");
    if (value.useInput()) require(value.value() != null && value.value().signum() >= 0,
        "입력값에 곱하는 단가에는 음수를 사용할 수 없습니다. 고정 금액 더하기를 선택해 차감액을 입력하세요.");
    money(value.value(), value.operation() == AdjustmentOperation.ADD ? "더할 금액" : "곱할 배율",
        value.operation() == AdjustmentOperation.ADD ? 2 : 6);
  }

  private static boolean safeNumber(BigDecimal number) {
    return number != null && number.precision() <= 24
        && (long) number.precision() - number.scale() <= 24 && Math.max(0, number.scale()) <= 6;
  }

  private static void validateCondition(Condition condition, Map<String, Question> questions) {
    require(condition != null && condition.operator() != null && questions.containsKey(condition.groupKey()), "조건 질문을 찾을 수 없습니다.");
    Question q = questions.get(condition.groupKey());
    if (choice(q.control())) {
      require(text(condition.fieldKey()).isBlank(), "선택 조건에 숫자 필드를 지정할 수 없습니다.");
      require(Set.of(Operator.EQ, Operator.NE, Operator.PRESENT, Operator.ABSENT).contains(condition.operator()), "선택 조건 연산자가 잘못되었습니다.");
      if (condition.operator() == Operator.EQ || condition.operator() == Operator.NE)
        require(!list(condition.choiceKeys()).isEmpty()
            && q.choices().stream().map(Choice::key).collect(Collectors.toSet()).containsAll(condition.choiceKeys()), "조건 보기를 찾을 수 없습니다.");
    } else {
      require(list(q.fields()).stream().anyMatch(f -> f.key().equals(condition.fieldKey())), "조건 입력 필드를 찾을 수 없습니다.");
      if (q.control() == Control.NUMBER && !Set.of(Operator.PRESENT, Operator.ABSENT).contains(condition.operator())) {
        require(safeNumber(condition.lower()), "숫자 조건 비교값을 입력해 주세요.");
        if (condition.operator() == Operator.RANGE) {
          require(safeNumber(condition.upper()) && condition.lower().compareTo(condition.upper()) <= 0, "숫자 조건 범위를 확인해 주세요.");
          require(condition.lower().compareTo(condition.upper()) != 0 || condition.lowerInclusive() && condition.upperInclusive(), "같은 시작·끝 값은 양쪽 포함이어야 합니다.");
        }
      } else if (q.control() == Control.FILE) require(Set.of(Operator.PRESENT, Operator.ABSENT).contains(condition.operator()), "파일 조건은 있음/없음만 지원합니다.");
      else if (q.control() != Control.NUMBER) require(Set.of(Operator.EQ, Operator.NE, Operator.PRESENT, Operator.ABSENT).contains(condition.operator()), "문자 조건 연산자가 잘못되었습니다.");
    }
  }

  public static Calculation calculate(Process process, List<PricingGroup> groups,
      Definition definition, Map<String, Answer> submitted) {
    Calculation calculation = calculateDraft(process, groups, definition, submitted);
    return calculation.evaluation() == null ? calculation : checkInputBindings(calculation, groups, definition);
  }

  /** An explicit single-term/editor draft may intentionally omit other price inputs. */
  public static Calculation calculateDraft(Process process, List<PricingGroup> groups,
      Definition definition, Map<String, Answer> submitted) {
    List<String> validation = validate(process, groups, definition);
    if (!validation.isEmpty()) return new Calculation(null, false, validation, List.of(), null);
    return calculateValidated(process, definition, submitted);
  }

  /** Interactive evaluation may arrive before a later matrix axis is answered.
   * Publication, inventory and final quotations always use the strict evaluator. */
  public static Calculation preview(Process process, List<PricingGroup> groups, Definition definition,
      Map<String, Answer> answers, boolean draft) {
    return preview(process, groups, definition, answers, draft, false);
  }

  public static Calculation preview(Process process, List<PricingGroup> groups, Definition definition,
      Map<String, Answer> answers, boolean draft, boolean termOnly) {
    List<String> invalid = validate(process, groups, definition);
    if (!invalid.isEmpty()) return new Calculation(null, false, invalid, List.of(), null);
    Evaluation evaluation = ProductStudioEngine.evaluate(process, answers);
    if (!evaluation.complete()) {
      Map<String, QuestionState> states = evaluation.questions().stream()
          .collect(Collectors.toMap(s -> s.question().key(), s -> s));
      List<TermResult> waiting = new ArrayList<>();
      List<Term> terms = ProductPricingBranches.expand(definition).terms();
      boolean hasLinkedTable = terms.stream().anyMatch(term -> matrix(term)
          && (term.xAxis().linked() || term.yAxis() != null && term.yAxis().linked()));
      for (Term term : terms) {
        if (!matrix(term) || inactiveReason(term, states.get(term.groupKey()), evaluation, states) != null) continue;
        for (Axis axis : new Axis[]{term.xAxis(), term.yAxis()}) {
          if (axis == null || !axis.linked()) continue;
          QuestionState source = states.get(axis.sourceGroup(term.groupKey()));
          if (source.visible() && source.allowed().contains(axis.sourceField())
              && missingPreviewField(answers, source.question().key(), axis.sourceField())) {
            waiting.add(new TermResult(term.key(), term.name(), false, null, label(source.question()) + " · "
                + fieldLabel(source.question(), axis.sourceField()) + " 입력 대기"));
          }
        }
      }
      if (hasLinkedTable) {
        List<String> errors = new ArrayList<>(evaluation.errors());
        for (QuestionState state : evaluation.questions()) {
          Answer raw = map(answers).get(state.question().key());
          for (Field field : list(state.question().fields())) if (missingPreviewField(answers, state.question().key(), field.key()))
            errors.remove(label(state.question()) + ": " + field.labels().customer() + ": 입력해 주세요.");
          if (blank(raw)) errors.remove(label(state.question()) + ": 보기를 선택해 주세요.");
        }
        return new Calculation(null, false, List.copyOf(errors), List.copyOf(waiting), evaluation);
      }
    }
    Calculation calculation = calculateEvaluated(definition, evaluation, !(draft && termOnly));
    return draft ? calculation : checkInputBindings(calculation, groups, definition);
  }

  private static boolean missingPreviewField(Map<String,Answer> answers, String question, String field) {
    Answer answer = map(answers).get(question);
    Object value = answer == null ? null : map(answer.fields()).get(field);
    return value == null || value instanceof String text && text.isBlank();
  }

  /** Internal batch entry after validate() has succeeded for this exact process and definition. */
  public static Calculation calculateValidated(Process process, Definition definition, Map<String, Answer> submitted) {
    return calculateEvaluated(definition, ProductStudioEngine.evaluate(process, map(submitted)));
  }

  // Same pricing graph, monetary checks and branch coverage as interactive pricing.
  static Calculation calculateEvaluated(Definition definition, Evaluation evaluated) {
    return calculateEvaluated(definition, evaluated, true);
  }

  // A validation partition can consist exclusively of discounts.
  static Calculation calculateEvaluated(Definition definition, Evaluation evaluated, boolean finalTotal) {
    Definition storedDefinition = definition;
    definition = ProductPricingBranches.expand(definition);
    List<String> errors = new ArrayList<>(evaluated.errors());
    Map<String, QuestionState> states = evaluated.questions().stream()
        .collect(Collectors.toMap(s -> s.question().key(), s -> s));
    ProductPricingGraph.Outcome outcome = ProductPricingGraph.calculate(definition.terms(), states,
        term -> rawTerm(term, evaluated, states));
    errors.addAll(outcome.errors());
    List<TermResult> results = outcome.terms();
    BigDecimal total = results.stream().filter(result -> result.role() == TermRole.PRICE
        && result.applied() && result.amount() != null).map(TermResult::amount)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
    // Independent PRICE terms are additions, including two tables on the same input.
    // Only an explicit conditional family is mutually exclusive. Coverage diagnostics
    // explain independent overlap/gaps and the editor requires review before saving.
    ProductPricingBranches.coverageIssues(definition, evaluated, results).stream().map(Issue::message).forEach(errors::add);
    if (finalTotal && evaluated.complete() && errors.isEmpty() && total.signum() < 0) errors.add("최종가격이 허용 범위를 벗어났습니다. 할인 적용 후 "
        + total.toPlainString() + "원입니다. 적용된 차감 항과 배율을 확인하여 합계를 0원 이상으로 조정하세요.");
    if (finalTotal && evaluated.complete() && errors.isEmpty() && total.compareTo(MAX_MONEY) > 0) errors.add("최종가격이 허용 범위를 벗어났습니다. 계산 합계: "
        + total.toPlainString() + "원 / 허용 한도: " + MAX_MONEY.toPlainString() + "원. 각 항의 입력 수량·단가와 동시 적용 조건을 확인해 주세요.");
    boolean complete = errors.isEmpty();
    return new Calculation(complete ? total.setScale(2, RoundingMode.HALF_UP) : null, complete,
        List.copyOf(errors), ProductPricingBranches.results(storedDefinition,results), evaluated);
  }

  private static ProductPricingGraph.Raw rawTerm(Term term, Evaluation evaluated,
      Map<String, QuestionState> states) {
    QuestionState state = states.get(term.groupKey());
    String inactive = inactiveReason(term, state, evaluated, states);
    if (inactive != null) return new ProductPricingGraph.Raw(false, BigDecimal.ZERO, inactive);
      try {
        BigDecimal amount;
        String explanation;
        switch (term.type()) {
          case FIXED -> {
            OptionRangePricing pricing = term.optionPricing();
            if (pricing == null) { amount = term.amount(); explanation = (role(term) == TermRole.FACTOR ? "고정 배율 " : "고정 ") + amount.toPlainString() + (role(term) == TermRole.FACTOR ? "" : "원"); }
            else {
              QuestionState numericState = states.get(pricing.groupKey());
              require(numericState != null && (numericState.visible() || numericState.question().fixed())
                  && numericState.errors().isEmpty() && numericState.allowed().contains(pricing.axis().fieldKey()),
                  "옵션 가격에 연결한 숫자 입력이 현재 분기에서 표시·허용되지 않거나 입력 오류가 있습니다. 적용 조건을 확인해 주세요.");
              BigDecimal value = input(evaluated.answers(), pricing.groupKey(), pricing.axis().fieldKey());
              int selected = matchingIndex(pricing.axis(), value);
              amount = selected < 0 ? pricing.aboveAmount() : pricing.amounts().get(selected);
              explanation = fieldLabel(numericState.question(), pricing.axis().fieldKey()) + " " + value.toPlainString()
                  + " → " + (selected < 0 ? "마지막 기준 " + pricing.axis().headers().get(pricing.axis().headers().size() - 1).toPlainString()
                      + (pricing.axis().operatorAt(pricing.axis().headers().size() - 1) == Threshold.LE ? " 초과" : " 이상")
                      : thresholdLabel(pricing.axis(), selected)) + " · 옵션 금액 " + amount.toPlainString()
                  + (role(term) == TermRole.FACTOR ? " (선택한 배율 적용)" : "원 (기본금액과 중복 가산하지 않음)");
            }
          }
          case MULTIPLY -> {
            amount = BigDecimal.ZERO;
            List<String> pieces = new ArrayList<>();
            for (String key : term.fieldKeys()) {
              BigDecimal value = input(evaluated.answers(), term.groupKey(), key);
              BigDecimal rate = term.rates().get(key);
              require(rate != null && rate.signum()>=0,"곱셈 단가에는 음수를 사용할 수 없습니다.");
              amount = amount.add(value.multiply(rate));
              pieces.add(fieldLabel(state.question(), key) + " " + value.toPlainString() + " × " + rate.toPlainString());
            }
            explanation = String.join(" + ", pieces);
          }
          default -> {
            BigDecimal x = matrixInput(term, term.xAxis(), "X축", evaluated, states);
            int column = term.xAxis().zeroAt(x) ? 0 : index(term.xAxis(), x);
            boolean free = term.xAxis().zeroAt(x);
            int row = 0;
            explanation = fieldLabel(states.get(term.xAxis().sourceGroup(term.groupKey())).question(), term.xAxis().sourceField()) + " " + x.toPlainString()
                + " → " + appliedLabel(term.xAxis(), x, column);
            if (term.type() == TermType.MATRIX_2D) {
              BigDecimal y = matrixInput(term, term.yAxis(), "Y축", evaluated, states);
              row = term.yAxis().zeroAt(y) ? 0 : index(term.yAxis(), y);
              free = free || term.yAxis().zeroAt(y);
              explanation += ", " + fieldLabel(states.get(term.yAxis().sourceGroup(term.groupKey())).question(), term.yAxis().sourceField()) + " " + y.toPlainString()
                  + " → " + appliedLabel(term.yAxis(), y, row);
            }
            amount = free ? BigDecimal.ZERO : term.values().get(row).get(column);
            if (free) explanation += " · 첫 기준값 이하 무료 구간 0원";
          }
        }
        require((role(term) == TermRole.PRICE || amount.signum() >= 0) && amount.abs().compareTo(MAX_MONEY) <= 0, (role(term) == TermRole.FACTOR ? "계산한 배율이 허용 범위를 벗어났습니다." : "계산한 항 금액이 허용 범위를 벗어났습니다.") + " 계산값: " + amount.toPlainString());
        BigDecimal baseAmount = amount;
        List<AdjustmentResult> adjustments = new ArrayList<>();
        for (PriceAdjustment adjustment : list(term.adjustments())) {
          QuestionState source = states.get(adjustment.groupKey());
          require(source != null && (source.visible() || source.question().fixed()) && source.errors().isEmpty()
              && source.allowed().contains(adjustment.axis().fieldKey()),
              adjustment.name() + ": 보정 기준 숫자 입력이 현재 분기에서 표시·허용되지 않거나 입력 오류가 있습니다. 금액 항의 적용 조건을 확인해 주세요.");
          BigDecimal numeric = input(evaluated.answers(), adjustment.groupKey(), adjustment.axis().fieldKey());
          int selected = matchingIndex(adjustment.axis(), numeric);
          AdjustmentValue operation = selected < 0 ? adjustment.above() : adjustment.values().get(selected);
          validateAdjustmentValue(operation);
          BigDecimal before = amount;
          BigDecimal operand = operation.useInput() ? numeric.multiply(operation.value()) : operation.value();
          amount = operation.operation() == AdjustmentOperation.ADD
              ? amount.add(operand) : amount.multiply(operand);
          require(amount.abs().compareTo(MAX_MONEY) <= 0,
              adjustment.name() + ": 보정 후 금액이 허용 범위를 벗어났습니다. 계산값: " + amount.toPlainString());
          String range = adjustmentRange(adjustment.axis(), selected);
          adjustments.add(new AdjustmentResult(adjustment.key(), adjustment.name(), adjustment.groupKey(),
              adjustment.axis().fieldKey(), numeric, operation.operation(), operand, before, amount, range));
          explanation += " → " + adjustment.name() + " (" + fieldLabel(source.question(), adjustment.axis().fieldKey())
              + " " + numeric.toPlainString() + ", " + range + "): " + before.stripTrailingZeros().toPlainString()
              + (operation.operation() == AdjustmentOperation.ADD ? " + " : " × ")
              + operand.stripTrailingZeros().toPlainString() + " = " + amount.stripTrailingZeros().toPlainString();
        }
        return new ProductPricingGraph.Raw(true, amount, explanation, baseAmount, List.copyOf(adjustments));
      } catch (IllegalArgumentException ex) {
        return new ProductPricingGraph.Raw(true, null, ex.getMessage());
      }
  }

  static boolean matrix(Term term) {
    return term.type() == TermType.MATRIX_1D || term.type() == TermType.MATRIX_2D;
  }

  private static String inactiveReason(Term term, QuestionState source, Evaluation evaluation,
      Map<String, QuestionState> states) {
    if (source == null) return "계산에 연결한 입력 그룹을 찾을 수 없습니다.";
    if (!(source.visible() || source.question().fixed())) return "현재 분기에서 계산에 연결한 질문이 표시되지 않습니다.";
    if (!source.errors().isEmpty()) return "연결한 질문의 입력 오류를 먼저 수정해 주세요: " + String.join(" / ", source.errors());
    if ((source.question().control() == Control.NUMBER || ProductStudioArithmetic.numeric(source.question()))
        && !source.allowed().containsAll(term.fieldKeys())) return "현재 분기에서 이 항의 숫자 입력 항목이 허용되지 않습니다.";
    if (choice(source.question().control())) {
      List<String> selected = list(source.answer().choices());
      if (selected.isEmpty() || !list(term.choiceKeys()).isEmpty()
          && selected.stream().noneMatch(term.choiceKeys()::contains)) return "이 항에 지정한 옵션이 선택되지 않았습니다.";
    }
    if (list(term.conditions()).isEmpty()) return null;
    java.util.function.Predicate<Condition> matches = condition -> {
      QuestionState state = states.get(condition.groupKey());
      // Reuse process matching; hidden questions/fields never satisfy even NE or ABSENT.
      return state != null && (state.visible() || state.question().fixed()) && state.errors().isEmpty()
          && evaluation.answers().containsKey(condition.groupKey())
          && (text(condition.fieldKey()).isBlank() || state.allowed().contains(condition.fieldKey()))
          && ProductStudioEngine.matches(condition, evaluation.answers().get(condition.groupKey()));
    };
    boolean applied = "ANY".equals(term.match()) ? term.conditions().stream().anyMatch(matches)
        : term.conditions().stream().allMatch(matches);
    return applied ? null : "추가 적용 조건이 충족되지 않았습니다 ("
        + ("ANY".equals(term.match()) ? "하나 이상 일치 필요" : "모두 일치 필요")
        + "). 조건의 질문·옵션이 현재 분기에 표시되는지도 확인해 주세요.";
  }

  static boolean conditionMatches(Condition condition, Evaluation evaluation, Map<String, QuestionState> states) {
    QuestionState state = states.get(condition.groupKey());
    return state != null && (state.visible() || state.question().fixed()) && state.errors().isEmpty()
        && evaluation.answers().containsKey(condition.groupKey())
        && (text(condition.fieldKey()).isBlank() || state.allowed().contains(condition.fieldKey()))
        && ProductStudioEngine.matches(condition, evaluation.answers().get(condition.groupKey()));
  }

  private static String fieldLabel(Question question, String key) {
    return pricingFields(question).stream().filter(f -> f.key().equals(key))
        .map(f -> f.labels().customer()).findFirst().orElse(key);
  }

  private static BigDecimal matrixInput(Term term, Axis axis, String axisName, Evaluation evaluated,
      Map<String, QuestionState> states) {
    String key = axis.sourceGroup(term.groupKey());
    if (axis.linked()) {
      QuestionState source = states.get(key);
      String question = label(source.question());
      require(source.visible() && source.allowed().contains(axis.sourceField()),
          axisName + "에 연결한 [" + question + "] 입력이 이 경로에서 생략됩니다. "
          + "가격표의 적용 조건과 높이 등 숫자 입력의 표시 조건을 맞춰 주세요. "
          + "설치 안 함처럼 무료인 선택은 별도 고정 0원 조건으로 지정할 수 있습니다.");
      Answer answer = evaluated.answers().get(key);
      require(answer != null && map(answer.fields()).get(axis.sourceField()) != null,
          axisName + "에 연결한 [" + question + " · " + fieldLabel(source.question(), axis.sourceField())
          + "] 값이 필요합니다. 적용 경로에서 입력을 필수로 설정하거나 항의 적용 조건을 확인해 주세요.");
    }
    return input(evaluated.answers(), key, axis.sourceField());
  }

  private static BigDecimal input(Map<String, Answer> answers, String group, String field) {
    Object value = map(answers.getOrDefault(group, empty()).fields()).get(field);
    require(value != null, "가격계산에 필요한 입력값이 없습니다. 해당 항의 입력 필드를 작성해 주세요.");
    BigDecimal numeric = number(value);
    require(numeric.signum() >= 0, "가격계산 입력값은 음수를 사용할 수 없습니다.");
    return numeric;
  }

  public static boolean lowerAxis(Axis axis) {
    return axis.operator() == Threshold.GE || axis.operator() == Threshold.GT;
  }

  private static String appliedLabel(Axis axis, BigDecimal value, int index) {
    return matchingIndex(axis, value) < 0 && axis.usesEdgeOutside()
        ? axis.headers().get(index).toPlainString() + " 기준 (표 밖 입력 · 끝 가격 적용)"
        : thresholdLabel(axis, index);
  }

  private static String thresholdLabel(Axis axis, int index) {
    String suffix = switch (axis.operatorAt(index)) {
      case LE -> " 이하"; case LT -> " 미만"; case GE -> " 이상"; case GT -> " 초과";
    };
    return axis.headers().get(index).toPlainString() + suffix;
  }

  private static String adjustmentRange(Axis axis, int selected) {
    int previous = selected < 0 ? axis.headers().size() - 1 : selected - 1;
    String lower = previous < 0 ? "" : axis.headers().get(previous).toPlainString()
        + (axis.operatorAt(previous) == Threshold.LE ? " 초과" : " 이상");
    return selected < 0 ? lower : (lower.isEmpty() ? "" : lower + " ~ ") + thresholdLabel(axis, selected);
  }

  private static int matchingIndex(Axis axis, BigDecimal value) {
    // validateAxis requires strictly increasing headers and a single direction.
    // Only the equal header can change sides when a column overrides inclusion.
    boolean lower = lowerAxis(axis);
    int lo=0, hi=axis.headers().size();
    while (lo<hi) {
      int mid=(lo+hi)>>>1;
      int cmp=value.compareTo(axis.headers().get(mid));
      boolean right=cmp>0 || (cmp==0 && (lower ? axis.operatorAt(mid)==Threshold.GE
                                                 : axis.operatorAt(mid)!=Threshold.LE));
      if (right) lo=mid+1; else hi=mid;
    }
    return lower ? lo-1 : lo==axis.headers().size() ? -1 : lo;
  }

  public static int index(Axis axis, BigDecimal value) {
    int selected = matchingIndex(axis, value);
    if (selected >= 0) return selected;
    int edge = lowerAxis(axis) ? 0 : axis.headers().size() - 1;
    if (axis.usesEdgeOutside()) return edge;
    throw new IllegalArgumentException("가격표 범위 밖: " + value.toPlainString() + "은 가격표의 "
        + (lowerAxis(axis) ? "최소" : "최대") + " 기준 " + thresholdLabel(axis, edge)
        + " 범위 밖입니다. 기준 행·열 또는 입력 제한을 확인해 주세요.");
  }

  private static void require(boolean valid, String message) {
    if (!valid) throw new IllegalArgumentException(message);
  }
}
