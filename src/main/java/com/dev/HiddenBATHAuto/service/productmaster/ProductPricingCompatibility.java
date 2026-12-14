package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Exact schema identity plus semantic copy/remap, independent of Spring/JPA/JSON libraries. */
public final class ProductPricingCompatibility {
  private ProductPricingCompatibility() {}
  public static String fingerprint(Process process, Map<String, Answer> fixed) {
    return hash(fingerprintIdentity(process,fixed));
  }
  private static Map<String,Object> fingerprintIdentity(Process process,Map<String,Answer> fixed) {
    Map<String,Object> identity=new LinkedHashMap<>();identity.put("process",process);identity.put("fixedAnswers",fixed);
    // Retain the established POSITION identity; current geometric validation restricts submitted layouts.
    if(externalPosition(process))identity.put("diagramPositionPolicy","EXTERNAL_NON_OVERLAP_V1");
    return identity;
  }
  /** Recognize only the exact interim diagram schema; changed processes still fail identity checks. */
  static boolean matchesDiagramR1(String stored, Process process, Map<String,Answer> fixed) {
    return stored!=null && !process.diagrams().isEmpty()
        && stored.equals(hash(fingerprintIdentity(process,fixed),false,true));
  }

  private static boolean externalPosition(Process process) {
    return process.diagrams().values().stream().anyMatch(c -> c != null && "POSITION".equals(c.mode()));
  }

  // R5 included inactive new fields in the hash. Recognize that exact layout only
  // when no numeric default was enabled (R5 did not hash its value).
  static boolean matchesR5(String stored, Process process, Map<String, Answer> fixed) {
    if (externalPosition(process)) return false;
    if (list(process.questions()).stream().flatMap(q -> list(q.fields()).stream()).anyMatch(Field::useDefault)) return false;
    return stored != null && stored.equals(hash(Map.of("process", process, "fixedAnswers", fixed), true));
  }

  /** Keep the stored pricing identity current only for an otherwise identical media-only edit. */
  public static Definition reconcileProcessMedia(Definition definition, Process current,
      Process proposed, Map<String, Answer> fixed) {
    if (definition == null) return null;
    String before = fingerprint(current, fixed), after = fingerprint(proposed, fixed);
    if (before.equals(after)) return definition;
    if (!canonical(ProductStudioMedia.withoutProcessAssets(current))
        .equals(canonical(ProductStudioMedia.withoutProcessAssets(proposed))))
      throw new IllegalStateException("가격계산식에 연결된 프로세스입니다. 안내 이미지·파일만 변경할 수 있습니다. "
          + "그룹·옵션·질문·분기·입력제한 변경은 가격계산식을 삭제한 뒤 다시 등록해 주세요.");
    if (!Objects.equals(definition.schemaFingerprint(), before))
      throw new IllegalStateException("기존 가격계산식과 현재 프로세스가 일치하지 않아 첨부파일을 변경할 수 없습니다. "
          + "가격계산식을 먼저 확인해 주세요.");
    return new Definition(definition.schemaVersion(), after, definition.terms(), definition.testAnswers());
  }
  public static String signature(Process process, Map<String, Answer> fixed, Set<Long> impactGroups) {
    KeyMap keys = new KeyMap(process);
    return hash(Map.of("process", canonicalProcess(process, keys),
        "fixedAnswers", mapAnswers(fixed, keys), "priceGroups", impactGroups.stream().sorted().toList()));
  }
  private static String hash(Object value) {
    return hash(value, false);
  }
  private static String hash(Object value, boolean r5) {return hash(value,r5,false);}
  private static String hash(Object value, boolean r5, boolean diagramR1) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(encode(canonical(value, r5, diagramR1)).getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException ex) {
      throw new IllegalStateException("가격 설정 해시를 생성할 수 없습니다.", ex);
    }
  }
  public static Object canonical(Object value) {
    return canonical(value, false);
  }
  private static Object canonical(Object value, boolean r5) {return canonical(value,r5,false);}
  private static Object canonical(Object value, boolean r5, boolean diagramR1) {
    if (value == null) return null;
    if (value instanceof Map<?, ?> source) {
      Map<String, Object> result = new TreeMap<>();
      source.forEach((key, item) -> result.put(key.toString(), canonical(item, r5, diagramR1)));
      return result;
    }
    if (value instanceof Collection<?> items) return items.stream().map(item -> canonical(item, r5, diagramR1)).toList();
    if (value instanceof Number number) return new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
    if (value instanceof Enum<?> item) return item.name();
    if (value.getClass().isRecord()) {
      Map<String, Object> result = new TreeMap<>();
      try {
        for (java.lang.reflect.RecordComponent component : value.getClass().getRecordComponents())
          if (!Set.of("helpDisplay", "confirmationMessage").contains(component.getName())) {
            String key = component.getName();
            // Badges never alter an answer, a branch, or a price. Preserve pre-badge identities.
            if (value instanceof Choice && "badge".equals(key)) continue;
            if ("placeholder".equals(key) && (r5 || !(value instanceof Field field && field.useDefault()))) continue;
            Object item = component.getAccessor().invoke(value);
            // The pre-unit schema already meant 1mm. Keep existing pricing identities valid.
            if (value instanceof com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Variant
                && "sizeStep".equals(key) && Integer.valueOf(1).equals(item)) continue;
            if (value instanceof com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Ref
                && "leading".equals(key) && item == null) continue;
            if (!diagramR1 && value instanceof com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Ref
                && "offset".equals(key) && (item == null || Integer.valueOf(0).equals(item))) continue;
            if (!diagramR1 && value instanceof com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Mark
                && (("fontSize".equals(key) && item == null)
                    || Set.of("bold", "italic", "underline").contains(key) && Boolean.FALSE.equals(item))) continue;
            if (value instanceof com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Variant && "workName".equals(key) && (item==null || item.toString().isEmpty())) continue;
            if (value instanceof com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Config && "answerFormat".equals(key) && item==null) continue;
            if ("diagrams".equals(key) && (item == null || ((Map<?,?>) item).isEmpty())) continue;
            if ("diagram".equals(key) && item == null) continue;
            if (item == null && Set.of("numericValue", "equalTo").contains(component.getName())) continue;
            if (!r5 && value instanceof Field && "useDefault".equals(key) && Boolean.FALSE.equals(item)) continue;
            if (!r5 && value instanceof Choice && "excludes".equals(key) && (item == null || ((List<?>) item).isEmpty())) continue;
            result.put(key, canonical(item, r5, diagramR1));
          }
      } catch (ReflectiveOperationException ex) {
        throw new IllegalStateException("가격 설정의 구조를 읽을 수 없습니다.", ex);
      }
      return result;
    }
    return value;
  }
  private static String encode(Object value) {
    if (value == null) return "n";
    if (value instanceof Map<?, ?> items) {
      StringBuilder result = new StringBuilder("m" + items.size() + ":");
      items.forEach((key, item) -> result.append(encode(key)).append(encode(item)));
      return result.toString();
    }
    if (value instanceof List<?> items) {
      StringBuilder result = new StringBuilder("l" + items.size() + ":");
      items.forEach(item -> result.append(encode(item)));
      return result.toString();
    }
    String string = String.valueOf(value);
    return (value instanceof Boolean ? "b" : "s") + string.length() + ":" + string;
  }

  /** Stable positional names preserve structure while allowing product-local UUID remapping. */
  private static final class KeyMap {
    final Map<String, String> questions = new LinkedHashMap<>();
    final Map<String, String> fields = new LinkedHashMap<>(), choices = new LinkedHashMap<>(), bundles = new LinkedHashMap<>();
    KeyMap(Process process) {
      for (int index = 0; index < process.questions().size(); index++) {
        Question q = process.questions().get(index);
        String prefix = "q" + index;
        questions.put(q.key(), prefix);
        if (ProductStudioArithmetic.numeric(q)) {
          Field value = ProductStudioArithmetic.valueField();
          fields.put(q.key() + ":" + value.key(), prefix + "_numeric");
          bundles.put(q.key() + ":" + ProductPricingEngine.bundleKey(value), prefix + "_numericBundle");
        }
        for (int i = 0; i < list(q.fields()).size(); i++) {
          Field f = q.fields().get(i);
          fields.put(q.key() + ":" + f.key(), prefix + "_f" + i);
          bundles.computeIfAbsent(q.key() + ":" + ProductPricingEngine.bundleKey(f), key -> prefix + "_b" + bundles.size());
        }
        for (int i = 0; i < list(q.choices()).size(); i++) choices.put(q.key() + ":" + q.choices().get(i).key(), prefix + "_c" + i);
      }
    }
    String q(String key) { return questions.getOrDefault(key, key); }
    String f(String q, String key) { return key == null ? null : fields.getOrDefault(q + ":" + key, key); }
    String c(String q, String key) { return choices.getOrDefault(q + ":" + key, key); }
    String b(String q, String key) { return key == null ? null : bundles.getOrDefault(q + ":" + key, key); }
    Condition condition(Condition c) {
      return new Condition(q(c.groupKey()), f(c.groupKey(), c.fieldKey()), c.operator(),
          list(c.choiceKeys()).stream().map(key -> c(c.groupKey(), key)).toList(), c.text(), c.lower(), c.upper(), c.lowerInclusive(), c.upperInclusive());
    }
  }

  private static Process canonicalProcess(Process process, KeyMap keys) {
    List<Question> questions = new ArrayList<>();
    for (Question q : process.questions()) {
      List<Field> fields = list(q.fields()).stream().map(f -> new Field(keys.f(q.key(), f.key()), f.labels(), f.namePart(),
          f.required(), f.allowNegative(), f.min(), f.max(), f.step(), f.minLength(), f.maxLength(), f.format(), f.unit(),
          f.extensions(), f.minFiles(), f.maxFiles(), f.maxFileMB(), null,
          text(f.bundleKey()).isBlank() ? null : keys.b(q.key(), f.bundleKey()), List.of(), "ALWAYS", f.useDefault() ? f.placeholder() : null, f.useDefault())).toList();
      List<Choice> choices = list(q.choices()).stream().map(c -> new Choice(keys.c(q.key(), c.key()), c.labels(), c.namePart(), List.of(), null, c.helpDisplay(), c.numericValue() == null ? null : new NumericValue(mapExpression(c.numericValue().expression(), keys)), list(c.excludes()).stream().map(key -> keys.c(q.key(), key)).sorted().toList())).toList();
      List<NumberCase> cases = new ArrayList<>();
      for (int i = 0; i < list(q.numberCases()).size(); i++) {
        NumberCase c = q.numberCases().get(i);
        cases.add(new NumberCase("case" + i, "case" + i, list(c.conditions()).stream().map(keys::condition).toList(), null));
      }
      Answer preset = q.preset() == null ? null : mapAnswer(q.key(), q.preset(), keys);
      questions.add(new Question(keys.q(q.key()), q.groupId(), q.labels(), q.control(), q.fixed(), q.visible(), q.required(),
          q.requireRule(), q.question(), null, choices, fields, List.of(), cases, preset));
    }
    List<Rule> rules = new ArrayList<>();
    for (int i = 0; i < list(process.rules()).size(); i++) {
      Rule r = process.rules().get(i);
      rules.add(new Rule("rule" + i, "rule" + i, r.match(), list(r.conditions()).stream().map(keys::condition).toList(),
          r.actions().stream().map(a -> new Action(keys.q(a.targetKey()), a.effect(), list(a.choiceKeys()).stream()
              .map(k -> keys.fields.containsKey(a.targetKey() + ":" + k) ? keys.f(a.targetKey(), k) : keys.c(a.targetKey(), k)).toList(), a.questionText())).toList()));
    }
    List<InputLimit> limits = new ArrayList<>();
    for (int i = 0; i < list(process.inputLimits()).size(); i++) {
      InputLimit limit = process.inputLimits().get(i);
      List<LimitCase> cases = new ArrayList<>();
      for (int j = 0; j < list(limit.cases()).size(); j++) {
        LimitCase c = limit.cases().get(j);
        cases.add(new LimitCase("case" + j, "case" + j, list(c.conditions()).stream().map(keys::condition).toList(), c.min(), c.max()));
      }
      limits.add(new InputLimit("limit" + i, "limit" + i, keys.q(limit.targetKey()), list(limit.fieldKeys()).stream().map(k -> keys.f(limit.targetKey(), k)).toList(),
          limit.aggregation(), limit.min(), limit.max(), keys.q(limit.sourceKey()), cases, mapExpression(limit.equalTo(), keys)));
    }
    List<InputNotice> notices = new ArrayList<>();
    for (int i = 0; i < list(process.notices()).size(); i++) {
      InputNotice n = process.notices().get(i);
      notices.add(new InputNotice("notice" + i, keys.q(n.targetKey()), keys.f(n.targetKey(), n.fieldKey()), n.message(), n.mode(), list(n.conditions()).stream().map(keys::condition).toList()));
    }
    Map<String, com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Config> diagrams = new LinkedHashMap<>();
    process.diagrams().forEach((owner,c) -> diagrams.put(keys.q(owner), ProductDiagramEngine.mapConfig(c, "diagram", keys::q, keys::f, keys::condition, owner)));
    return new Process(process.schemaVersion(), questions, rules, limits, notices, process.confirmationMessage(), diagrams);
  }

  private static List<ArithmeticToken> mapExpression(List<ArithmeticToken> expression, KeyMap keys) {
    return expression == null ? null : expression.stream().map(t -> new ArithmeticToken(t.kind(),
        keys.q(t.groupKey()), keys.f(t.groupKey(), t.fieldKey()), t.value())).toList();
  }

  private static Answer mapAnswer(String question, Answer answer, KeyMap keys) {
    Map<String, Object> fields = new LinkedHashMap<>();
    map(answer.fields()).forEach((key, value) -> fields.put(keys.f(question, key), value));
    return new Answer(list(answer.choices()).stream().map(k -> keys.c(question, k)).toList(), fields);
  }
  private static Map<String, Answer> mapAnswers(Map<String, Answer> answers, KeyMap keys) {
    Map<String, Answer> result = new LinkedHashMap<>();
    map(answers).forEach((q, answer) -> result.put(keys.q(q), mapAnswer(q, answer, keys)));
    return result;
  }

  public static Definition remap(Definition definition, Process source, Process target, String fingerprint) {
    KeyMap from = new KeyMap(source), to = new KeyMap(target);
    Map<String, String> targetQuestion = invert(to.questions);
    Map<String, String> targetField = invert(to.fields), targetChoice = invert(to.choices), targetBundle = invert(to.bundles);
    java.util.function.Function<String, String> question = key -> requiredKey(targetQuestion.get(from.q(key)));
    java.util.function.BiFunction<String, String, String> field = (q, key) -> key == null ? null
        : unqualified(requiredKey(targetField.get(from.f(q, key))));
    java.util.function.BiFunction<String, String, String> choice = (q, key) -> unqualified(requiredKey(targetChoice.get(from.c(q, key))));
    java.util.function.Function<Condition, Condition> condition = c -> new Condition(question.apply(c.groupKey()),
        text(c.fieldKey()).isBlank() ? c.fieldKey() : field.apply(c.groupKey(), c.fieldKey()), c.operator(),
        list(c.choiceKeys()).stream().map(k -> choice.apply(c.groupKey(), k)).toList(), c.text(), c.lower(), c.upper(), c.lowerInclusive(), c.upperInclusive());
    // Allocate every new key before remapping references, including forward references.
    // The copied graph must never retain a source term or link identity.
    Map<String, String> termKeys = new LinkedHashMap<>();
    for (Term term : list(definition.terms())) {
      if (text(term.key()).isBlank() || termKeys.putIfAbsent(term.key(), UUID.randomUUID().toString()) != null)
        throw new IllegalArgumentException("복사할 가격 항의 식별자가 없거나 중복됩니다.");
    }
    List<Term> terms = new ArrayList<>();
    for (Term term : list(definition.terms())) {
      Map<String, BigDecimal> rates = new LinkedHashMap<>();
      map(term.rates()).forEach((k, v) -> rates.put(field.apply(term.groupKey(), k), v));
      Axis x = term.xAxis() == null ? null : copyAxis(term.xAxis(), (term.xAxis().linked() ? question.apply(term.xAxis().sourceGroup(term.groupKey())) + ":" : "") + field.apply(term.xAxis().sourceGroup(term.groupKey()), term.xAxis().sourceField()));
      Axis y = term.yAxis() == null ? null : copyAxis(term.yAxis(), (term.yAxis().linked() ? question.apply(term.yAxis().sourceGroup(term.groupKey())) + ":" : "") + field.apply(term.yAxis().sourceGroup(term.groupKey()), term.yAxis().sourceField()));
      String bundle = text(term.bundleKey()).isBlank() ? null : unqualified(requiredKey(targetBundle.get(from.b(term.groupKey(), term.bundleKey()))));
      OptionRangePricing pricing = term.optionPricing();
      OptionRangePricing mappedPricing = pricing == null ? null : new OptionRangePricing(
          question.apply(pricing.groupKey()), copyAxis(pricing.axis(), field.apply(pricing.groupKey(), pricing.axis().fieldKey())),
          copyList(pricing.amounts()), pricing.aboveAmount());
      List<MultiplierLink> multipliers = list(term.multipliers()).stream().map(link -> new MultiplierLink(
          UUID.randomUUID().toString(), link.name(), list(link.termKeys()).stream()
              .map(key -> requiredTermKey(termKeys.get(key))).toList(), link.aggregation())).toList();
      // A correction belongs to its owning term. Re-key and deep-copy it with that term;
      // copying a formula must not share editable ranges or retain source question identities.
      List<PriceAdjustment> adjustments = list(term.adjustments()).stream().map(adjustment -> new PriceAdjustment(
          UUID.randomUUID().toString(), adjustment.name(), question.apply(adjustment.groupKey()),
          copyAxis(adjustment.axis(), field.apply(adjustment.groupKey(), adjustment.axis().fieldKey())),
          adjustment.values() == null ? null : adjustment.values().stream()
              .map(ProductPricingCompatibility::copyAdjustmentValue).toList(),
          copyAdjustmentValue(adjustment.above()),adjustment.sameGroupOnly())).toList();
      terms.add(new Term(requiredTermKey(termKeys.get(term.key())), term.name(), question.apply(term.groupKey()), bundle,
          list(term.fieldKeys()).stream().map(k -> field.apply(term.groupKey(), k)).toList(), term.type(), term.amount(), rates, x, y,
          term.values() == null ? null : term.values().stream().map(ProductPricingCompatibility::copyList).toList(),
          term.match(), list(term.conditions()).stream().map(condition).toList(), list(term.choiceKeys()).stream().map(k -> choice.apply(term.groupKey(), k)).toList(), mappedPricing,
          term.optionTarget() == null ? null : new OptionTarget(question.apply(term.optionTarget().groupKey()),
              choice.apply(term.optionTarget().groupKey(), term.optionTarget().choiceKey())), term.role(), multipliers, adjustments,
          list(term.branches()).isEmpty() ? List.of() : remap(new Definition(definition.schemaVersion(),
              definition.schemaFingerprint(), term.branches(), Map.of()), source, target, fingerprint).terms()));
    }
    Map<String, Answer> answers = new LinkedHashMap<>();
    map(definition.testAnswers()).forEach((q, answer) -> {
      Map<String, Object> fields = new LinkedHashMap<>();
      map(answer.fields()).forEach((key, value) -> fields.put(field.apply(q, key), copyValue(value)));
      var layout = answer.diagram() == null ? null : ProductDiagramEngine.remapLayout(answer.diagram(), source.diagrams().get(q), target.diagrams().get(question.apply(q)));
      answers.put(question.apply(q), new Answer(list(answer.choices()).stream().map(k -> choice.apply(q, k)).toList(), fields, layout));
    });
    return new Definition(definition.schemaVersion(), fingerprint, terms, answers);
  }
  private static AdjustmentValue copyAdjustmentValue(AdjustmentValue value) {
    return value == null ? null : new AdjustmentValue(value.operation(), value.value(), value.useInput());
  }
  private static Axis copyAxis(Axis axis, String fieldKey) {
    return new Axis(fieldKey, axis.operator(), copyList(axis.headers()), copyList(axis.operators()), axis.outsidePolicy(), axis.zeroThrough());
  }
  private static <T> List<T> copyList(List<T> values) {
    return values == null ? null : new ArrayList<>(values);
  }
  // Answer fields may contain mutable file-ID lists or structured input values.
  private static Object copyValue(Object value) {
    if (value instanceof List<?> values) return values.stream().map(ProductPricingCompatibility::copyValue).toList();
    if (value instanceof Map<?, ?> values) {
      Map<Object, Object> copied = new LinkedHashMap<>();
      values.forEach((key, item) -> copied.put(key, copyValue(item)));
      return copied;
    }
    return value;
  }
  private static String requiredTermKey(String key) {
    if (key == null) throw new IllegalArgumentException("복사할 배율이 참조하는 가격 항이 없습니다. 배율 연결을 확인해 주세요.");
    return key;
  }
  private static String requiredKey(String key) {
    if (key == null) throw new IllegalArgumentException("복사할 프로세스 키를 연결할 수 없습니다. 그룹·옵션·입력묶음 구성을 확인해 주세요.");
    return key;
  }
  private static String unqualified(String key) { return key.substring(key.indexOf(':') + 1); }
  private static Map<String, String> invert(Map<String, String> original) {
    Map<String, String> inverse = new HashMap<>();
    original.forEach((key, value) -> inverse.put(value, key));
    return inverse;
  }
}
