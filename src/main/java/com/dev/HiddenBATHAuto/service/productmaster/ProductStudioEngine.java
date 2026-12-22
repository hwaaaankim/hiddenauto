package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Deterministic forward-only rule interpreter; shared by preview, publication and public
 * evaluation.
 */
public final class ProductStudioEngine {
  private ProductStudioEngine() {}

  public static final int MAX_QUESTIONS = 100;
  public static final int MAX_RULES = 200;
  static final int MAX_VALIDATION_VISITS = 500_000;
  static final int MAX_VALIDATION_ATTEMPTS = 2_000_000;
  public static final int MAX_SCENARIOS = 20_000;
  private static final Set<String> FORMATS = Set.of("ANY", "EMAIL", "PHONE", "ALPHANUMERIC");

  public static <T> List<T> list(List<T> value) {
    return value == null ? List.of() : value;
  }

  public static <K, V> Map<K, V> map(Map<K, V> value) {
    return value == null ? Map.of() : value;
  }

  public static boolean choice(Control type) {
    return type == Control.RADIO || type == Control.CHECKBOX;
  }

  public static String text(String value) {
    return value == null ? "" : value;
  }

  public static Answer empty() {
    return new Answer(List.of(), Map.of());
  }

  public static boolean blank(Answer a) {
    return a == null || (list(a.choices()).isEmpty() && map(a.fields()).isEmpty());
  }

  public static String label(Question q) {
    return q.labels() == null || text(q.labels().customer()).isBlank()
        ? q.key()
        : q.labels().customer();
  }

  static void issue(
      List<Issue> issues, String severity, String code, String at, String message) {
    issue(issues, severity, code, at, message, null);
  }

  static void issue(
      List<Issue> issues, String severity, String code, String at, String message, String target) {
    if (issues.size() >= 200) {
      if ("ERROR".equals(severity) && issues.stream().noneMatch(i -> "ERROR".equals(i.severity())))
        issues.set(199, new Issue(severity, code, at, message, target));
      if (issues.size() == 200)
        issues.add(
            new Issue(
                "WARNING",
                "ISSUE_LIMIT",
                "검증 결과",
                "오류·안내가 많아 처음 200개를 표시합니다. 표시된 내용을 수정하고 다시 검증해 주세요."));
      return;
    }
    Issue issue = new Issue(severity, code, at, message, target);
    if (!issues.contains(issue)) issues.add(issue);
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  public static void labels(Labels labels, int max) {
    require(labels != null, "표시명을 입력해 주세요.");
    for (String s :
        List.of(text(labels.customer()), text(labels.production()), text(labels.management())))
      require(!s.isBlank() && s.length() <= max, "고객·생산팀·관리팀 표시명은 1~" + max + "자여야 합니다.");
  }

  public static String normalizedLabel(String value) {
    return java.text.Normalizer.normalize(text(value).strip(), java.text.Normalizer.Form.NFC);
  }

  /** Questions and groups have one customer name; retain the existing JSON/DB label shape. */
  public static Labels customerLabels(Labels labels) {
    String name = normalizedLabel(labels == null ? null : labels.customer());
    return new Labels(name, name, name);
  }

  public static void customerLabel(Labels labels, int max) {
    require(
        labels != null && !text(labels.customer()).isBlank() && text(labels.customer()).length() <= max,
        "고객용 질문 이름은 1~" + max + "자여야 합니다.");
  }

  public static void uniqueLabels(List<Labels> items, String subject) {
    for (int audience = 0; audience < 3; audience++) {
      Set<String> seen = new HashSet<>();
      for (Labels item : items) {
        require(item != null, subject + " 표시명을 입력해 주세요.");
        String value =
            switch (audience) {
              case 0 -> item.customer();
              case 1 -> item.production();
              default -> item.management();
            };
        String canonical = normalizedLabel(value).toLowerCase(java.util.Locale.ROOT);
        require(
            seen.add(canonical),
            subject
                + "의 "
                + List.of("고객용", "생산팀용", "관리팀용").get(audience)
                + " 표시명이 중복됩니다: "
                + text(value));
      }
    }
  }

  public static void fields(Control type, List<Field> fields, boolean allowEmpty) {
    require(type != null, "입력 방식을 선택해 주세요.");
    require(list(fields).size() <= 20, "한 그룹의 입력 필드는 최대 20개입니다.");
    if (choice(type)) {
      require(list(fields).isEmpty(), "선택형과 입력형을 같은 그룹에 섞을 수 없습니다.");
      return;
    }
    require(allowEmpty || !list(fields).isEmpty(), "입력 필드를 한 개 이상 등록해 주세요.");
    // Independent price/visibility bundles may use the same W/D captions; within one bundle
    // a label must remain unique. Simultaneously visible duplicates are checked at evaluation.
    if (type == Control.NUMBER) {
      Map<String, List<Labels>> bundles = new LinkedHashMap<>();
      for (Field f : list(fields)) if (f != null)
        bundles.computeIfAbsent(text(f.bundleKey()), k -> new ArrayList<>()).add(f.labels());
      for (List<Labels> bundle : bundles.values()) uniqueLabels(bundle, "입력 묶음의 필드");
    } else uniqueLabels(list(fields).stream().map(f -> f == null ? null : f.labels()).toList(), "입력 필드");
    Set<String> ids = new HashSet<>();
    for (Field f : list(fields)) {
      require(f != null, "빈 입력 필드는 허용하지 않습니다.");
      require(
          f.key() != null && f.key().matches("[A-Za-z0-9_-]{1,80}") && ids.add(f.key()),
          "입력 필드 value가 중복되거나 올바르지 않습니다.");
      labels(f.labels(), 120);
      require(text(f.bundleKey()).isBlank() || f.bundleKey().matches("[A-Za-z0-9_-]{1,80}"),
          "입력 묶음 value가 올바르지 않습니다.");
      require(list(f.assetIds()).size() <= 20 && list(f.assetIds()).stream().allMatch(id -> id != null && !id.isBlank()),
          "입력 필드의 이미지/파일은 최대 20개이며 빈 파일 value는 허용하지 않습니다.");
      require(text(f.guide()).length() <= 2000, "안내메시지는 2,000자 이하입니다.");
      require(
          text(f.namePart()).length() <= 160 && text(f.unit()).length() <= 20,
          "필드 이름 구성 문자 또는 단위가 너무 깁니다.");
      if (type == Control.NUMBER) {
        require(text(f.placeholder()).isBlank() || text(f.placeholder()).length() <= 40
            && text(f.placeholder()).matches("-?[0-9]+(?:\\.[0-9]+)?"), "placeholder는 빈칸 또는 숫자로 입력해 주세요.");
        if (f.useDefault()) {
          require(!text(f.placeholder()).isBlank(), "실제 기본값을 입력해 주세요.");
          String error = valueError(type, f, f.placeholder());
          require(error == null, f.labels().management() + " 기본값: " + error);
        }
        for (BigDecimal n : Arrays.asList(f.min(), f.max(), f.step()))
          require(
              n == null || (n.abs().compareTo(new BigDecimal("1000000000")) <= 0 && n.scale() <= 3),
              "숫자 조건은 ±10억 이하, 소수 셋째 자리까지 가능합니다.");
        require(
            f.min() == null || f.max() == null || f.min().compareTo(f.max()) <= 0,
            "최소값은 최대값보다 클 수 없습니다.");
        require(f.step() == null || f.step().signum() > 0, "입력 간격은 0보다 커야 합니다.");
        require(
            f.allowNegative() || (f.min() == null || f.min().signum() >= 0),
            "음수 불가 필드의 최소값은 음수일 수 없습니다.");
        require(
            f.allowNegative() || (f.max() == null || f.max().signum() >= 0),
            "음수 불가 필드의 최대값은 음수일 수 없습니다.");
      }
      if (type == Control.TEXT || type == Control.TEXTAREA) {
        int lo = f.minLength() == null ? 0 : f.minLength(),
            hi = f.maxLength() == null ? 500 : f.maxLength();
        require(
            lo >= 0 && hi >= 1 && hi <= 10000 && lo <= hi, "문자 길이는 최소 0~최대 10,000자 범위로 설정해 주세요.");
        require(f.format() == null || FORMATS.contains(f.format()), "지원하지 않는 문자 검증 형식입니다.");
      }
      if (type == Control.FILE) {
        require(
            f.maxFiles() != null && f.maxFiles() >= 1 && f.maxFiles() <= 20,
            "파일 수는 1~20개로 설정해 주세요.");
        require(
            f.minFiles() == null || (f.minFiles() >= 0 && f.minFiles() <= f.maxFiles()),
            "최소 파일 수가 잘못되었습니다.");
        require(
            f.maxFileMB() != null && f.maxFileMB() >= 1 && f.maxFileMB() <= 20,
            "파일당 용량은 1~20MB입니다.");
        require(!list(f.extensions()).isEmpty(), "허용 확장자를 하나 이상 선택해 주세요.");
        require(
            Set.of(
                    "jpg", "jpeg", "png", "gif", "webp", "pdf", "txt", "csv", "xlsx", "xls", "docx",
                    "doc", "pptx", "ppt", "zip", "hwp", "hwpx")
                .containsAll(f.extensions()),
            "지원하지 않는 파일 확장자입니다.");
      }
    }
  }

  public static List<Issue> structure(Process process) {
    return structure(process, Set.of());
  }

  private static List<Issue> structure(Process process, Set<String> pending) {
    List<Issue> issues = new ArrayList<>();
    if (process == null
        || process.schemaVersion() != 2
        || list(process.questions()).isEmpty()
        || list(process.questions()).size() > MAX_QUESTIONS
        || list(process.rules()).size() > MAX_RULES) {
      issue(issues, "ERROR", "SCHEMA", "프로세스", "질문 1~100개, 규칙 200개 이하의 버전 2 프로세스가 필요합니다.");
      return issues;
    }
    Map<String, Question> byKey = new LinkedHashMap<>();
    Map<String, Integer> order = new HashMap<>();
    for (Question q : process.questions()) {
      if (q == null) {
        issue(issues, "ERROR", "QUESTION", "프로세스", "빈 질문이 있습니다.");
        continue;
      }
      if (q.key() == null
          || !q.key().matches("[A-Za-z0-9_-]{1,80}")
          || byKey.put(q.key(), q) != null)
        issue(issues, "ERROR", "KEY", text(q.key()), "질문 value가 중복되거나 올바르지 않습니다.");
      order.put(q.key(), order.size());
      try {
        customerLabel(q.labels(), 80);
        fields(q.control(), q.fields(), q.fixed() || pending.contains(q.key()));
        require(
            text(q.question()).length() <= 300 && text(q.guide()).length() <= 1000,
            "질문/도움말 길이를 확인해 주세요.");
        if (choice(q.control())) {
          require((pending.contains(q.key()) || !list(q.choices()).isEmpty()) && list(q.choices()).size() <= 200, "보기는 1~200개여야 합니다.");
          for (Choice c : list(q.choices())) if (c != null) for (String key : list(c.excludes()))
            require(q.control() == Control.CHECKBOX && !c.key().equals(key) && list(q.choices()).stream().anyMatch(other -> other != null && other.key().equals(key)), "함께 선택할 수 없는 보기 설정을 확인해 주세요.");
          uniqueLabels(list(q.choices()).stream().map(c -> c == null ? null : c.labels()).toList(), "보기");
          Set<String> keys = new HashSet<>();
          for (Choice c : list(q.choices())) {
            require(
                c != null
                    && c.key() != null
                    && c.key().matches("[A-Za-z0-9_-]{1,80}")
                    && keys.add(c.key()),
                "보기 value가 중복되거나 올바르지 않습니다.");
            labels(c.labels(), q.fixed() ? 200 : 120);
            ProductOptionBadge.normalize(c.badge());
            require(text(c.guide()).length() <= 2000, "안내메시지는 2,000자 이하입니다.");
            require(text(c.namePart()).length() <= 160, "제품명 구성 문자는 160자 이하입니다.");
          }
        } else require(list(q.choices()).isEmpty(), "입력형에는 선택 보기를 등록할 수 없습니다.");
      } catch (IllegalArgumentException e) {
        issue(issues, "ERROR", "QUESTION", label(q), e.getMessage(), q.key());
      }
    }
    Set<String> ruleKeys = new HashSet<>();
    for (Rule r : list(process.rules())) {
      if (r == null) {
        issue(issues, "ERROR", "RULE", "프로세스", "빈 규칙이 있습니다.");
        continue;
      }
      String at = text(r.name());
      try {
        require(
            r.key() != null && r.key().matches("[A-Za-z0-9_-]{1,80}") && ruleKeys.add(r.key()),
            "규칙 value가 중복되거나 올바르지 않습니다.");
        require(!at.isBlank() && at.length() <= 120, "규칙명을 1~120자로 입력해 주세요.");
        require("ALL".equals(r.match()) || "ANY".equals(r.match()), "조건 결합은 ALL 또는 ANY입니다.");
        require(
            !list(r.conditions()).isEmpty()
                && r.conditions().size() <= 20
                && !list(r.actions()).isEmpty()
                && r.actions().size() <= 40,
            "규칙에 조건(최대 20개)과 결과(최대 40개)가 필요합니다.");
        int lastSource = -1;
        for (Condition c : r.conditions()) {
          require(
              c != null && c.operator() != null && byKey.containsKey(c.groupKey()),
              "조건의 원본 질문이 없습니다.");
          Question q = byKey.get(c.groupKey());
          lastSource = Math.max(lastSource, order.get(c.groupKey()));
          if (choice(q.control())) {
            require(c.fieldKey() == null || c.fieldKey().isBlank(), "선택형 조건에 입력 필드를 지정할 수 없습니다.");
            require(
                Set.of(Operator.EQ, Operator.NE, Operator.PRESENT, Operator.ABSENT)
                    .contains(c.operator()),
                "선택형 조건의 연산자가 잘못되었습니다.");
            if (c.operator() == Operator.EQ || c.operator() == Operator.NE)
              require(
                  !list(c.choiceKeys()).isEmpty()
                      && q.choices().stream()
                          .map(Choice::key)
                          .collect(Collectors.toSet())
                          .containsAll(c.choiceKeys()),
                  "조건에서 선택한 보기가 없습니다.");
          } else {
            Field f =
                list(q.fields()).stream()
                    .filter(x -> x.key().equals(c.fieldKey()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("조건의 입력 필드가 없습니다."));
            if (q.control() == Control.NUMBER
                && c.operator() != Operator.PRESENT
                && c.operator() != Operator.ABSENT) {
              require(c.lower() != null, "숫자 비교값을 입력해 주세요.");
              require(
                  c.operator() != Operator.RANGE
                      || (c.upper() != null && c.lower().compareTo(c.upper()) <= 0),
                  "숫자 구간의 시작과 끝을 확인해 주세요.");
              if (c.operator() == Operator.RANGE && c.lower().compareTo(c.upper()) == 0)
                require(c.lowerInclusive() && c.upperInclusive(), "시작과 끝이 같은 구간은 양쪽을 포함해야 합니다.");
            } else if (q.control() == Control.FILE)
              require(
                  c.operator() == Operator.PRESENT || c.operator() == Operator.ABSENT,
                  "파일 조건은 있음/없음만 가능합니다.");
            else if (q.control() != Control.NUMBER)
              require(
                  Set.of(Operator.EQ, Operator.NE, Operator.PRESENT, Operator.ABSENT)
                      .contains(c.operator()),
                  "문자 조건의 연산자가 잘못되었습니다.");
            require(f != null, "입력 필드를 확인해 주세요.");
          }
        }
        for (Action a : r.actions()) {
          require(
              a != null && a.effect() != null && byKey.containsKey(a.targetKey()),
              "결과 질문을 선택해 주세요.");
          Question target = byKey.get(a.targetKey());
          require(
              order.get(a.targetKey()) > lastSource,
              "조건은 원본보다 뒤에 있는 질문에만 연결할 수 있습니다. 질문 순서를 확인해 주세요.");
          require(!target.fixed(), "제품의 고정 사양은 조건으로 변경할 수 없습니다.");
          if (a.effect() == Effect.RENAME)
            require(
                !text(a.questionText()).isBlank() && text(a.questionText()).length() <= 300,
                "변경할 질문 내용을 1~300자로 입력해주세요.");
          if (a.effect() == Effect.ALLOW) {
            Set<String> keys = choice(target.control())
                ? target.choices().stream().map(Choice::key).collect(Collectors.toSet())
                : target.control() == Control.NUMBER
                    ? target.fields().stream().map(Field::key).collect(Collectors.toSet()) : Set.of();
            require(!list(a.choiceKeys()).isEmpty() && keys.containsAll(a.choiceKeys()),
                "표시할 보기 또는 숫자 입력필드를 한 개 이상 선택해 주세요. 질문 생략은 '건너뜀'을 사용합니다.");
            if (target.control() == Control.NUMBER) {
              Set<String> selected = new HashSet<>(a.choiceKeys());
              Set<String> bundles = target.fields().stream().filter(f -> selected.contains(f.key()))
                  .map(Field::bundleKey).filter(b -> b != null && !b.isBlank()).collect(Collectors.toSet());
              require(target.fields().stream().filter(f -> bundles.contains(f.bundleKey()))
                      .allMatch(f -> selected.contains(f.key())),
                  "숫자 입력묶음은 전체 필드를 함께 표시해야 합니다. 묶음에 속한 모든 필드를 선택해 주세요.");
            }
          }
        }
      } catch (IllegalArgumentException e) {
        issue(issues, "ERROR", "RULE", at, e.getMessage());
      }
    }
    if (issues.isEmpty()) ProductStudioConstraints.structure(process, issues);
    if (issues.isEmpty()) issues.addAll(ProductStudioArithmetic.structure(process));
    if (issues.isEmpty()) issues.addAll(ProductDiagramEngine.structure(process));
    return issues;
  }

  public static Evaluation evaluate(Process process, Map<String, Answer> submitted) {
    List<Issue> schema = structure(process);
    if (!schema.isEmpty())
      throw new IllegalArgumentException(
          schema.stream().map(Issue::message).distinct().collect(Collectors.joining(" / ")));
    return evaluateChecked(process, submitted);
  }

  private static Evaluation evaluateChecked(Process process, Map<String, Answer> submitted) {
    return evaluatePrefix(process, submitted, process.questions().size());
  }

  public static Evaluation evaluateWithDiagrams(Process process, Map<String, Answer> submitted) {
    List<Issue> schema = structure(process);
    if (!schema.isEmpty()) throw new IllegalArgumentException(schema.stream().map(Issue::message).distinct().collect(Collectors.joining(" / ")));
    return evaluatePrefix(process, submitted, process.questions().size(), true);
  }

  static Evaluation evaluatePrefix(Process process, Map<String, Answer> submitted, int count) {
    return evaluatePrefix(process, submitted, count, false);
  }

  private static Evaluation evaluatePrefix(Process process, Map<String, Answer> submitted, int count, boolean verifyDiagrams) {
    return evaluateRange(process, submitted, count, verifyDiagrams, null, null, new RuleIndex(process));
  }

  // Only for depth-first validation. The caller owns the prefix for this
  // exact process and never changes earlier answers while enumerating siblings.
  static Evaluation appendValidationQuestion(Process process, Map<String,Answer> submitted, Evaluation before) {
    return evaluateRange(process, submitted, before.questions().size()+1, false, before, null, new RuleIndex(process));
  }

  // Owned by one exact process and one invocation. Never cache outcomes or answers here.
  static final class RuleIndex {
    final Map<String,List<Rule>> rulesByTarget = new HashMap<>();
    final Set<String> numericBranches = new HashSet<>();
    RuleIndex(Process process) {
      for (Rule rule : list(process.rules())) {
        Set<String> targets = new HashSet<>();
        for (Action action : rule.actions()) {
          if (targets.add(action.targetKey()))
            rulesByTarget.computeIfAbsent(action.targetKey(), ignored -> new ArrayList<>()).add(rule);
          if (action.effect()==Effect.ALLOW) numericBranches.add(action.targetKey());
        }
      }
    }
  }
  static Evaluation appendIndexed(Process process, Map<String,Answer> submitted, Evaluation before, RuleIndex plan) {
    return evaluateRange(process,submitted,before.questions().size()+1,false,before,null,plan);
  }

  private static final class ProbeErrors {
    final List<String> configuration = new ArrayList<>();
    String arithmetic;
  }

  private static Evaluation evaluateRange(Process process, Map<String, Answer> submitted, int count,
      boolean verifyDiagrams, Evaluation before, ProbeErrors probeErrors, RuleIndex plan) {
    Map<String, Answer> normalized = new LinkedHashMap<>();
    List<QuestionState> states = new ArrayList<>();
    List<String> allErrors = new ArrayList<>();
    Set<String> visited = new HashSet<>(), hidden = new HashSet<>(), hiddenFields = new HashSet<>();
    var rulesByTarget = plan.rulesByTarget;
    if (before != null) {
      normalized.putAll(before.answers());
      visited.addAll(normalized.keySet());
      allErrors.addAll(before.errors());
      states.addAll(before.questions());
      for (int i=0;i<states.size();i++) {
        Question original = process.questions().get(i);
        QuestionState state = states.get(i);
        if (!original.key().equals(state.question().key())) throw new IllegalStateException("가격 검증 질문 순서 불일치");
        if (!state.visible() && !original.fixed()) hidden.add(original.key());
        if (original.control()==Control.NUMBER) for (Field field : list(original.fields()))
          if (!state.allowed().contains(field.key())) hiddenFields.add(original.key()+":"+field.key());
      }
    }
    for (Question q : process.questions().subList(states.size(), count)) {
      boolean visible = q.visible(), required = q.required();
      LinkedHashSet<String> allowed = (choice(q.control())
          ? list(q.choices()).stream().map(Choice::key) : list(q.fields()).stream().map(Field::key))
          .collect(Collectors.toCollection(LinkedHashSet::new));
      List<Rule> matched = rulesByTarget.getOrDefault(q.key(),List.of()).stream()
          .filter(r -> matches(r, normalized, visited, hiddenFields)).toList();
      List<Action> applied = matched.stream().flatMap(r -> r.actions().stream())
          .filter(a -> a.targetKey().equals(q.key())).toList();
      Set<Effect> effects = applied.stream().map(Action::effect).collect(Collectors.toSet());
      for (Action a : applied) switch (a.effect()) {
        case RENAME -> {}
        case SHOW -> visible = true;
        case HIDE -> visible = false;
        case REQUIRE -> required = true;
        case OPTIONAL -> required = false;
        case ALLOW -> { allowed.clear(); allowed.addAll(list(a.choiceKeys())); }
      }
      List<String> errors = new ArrayList<>();
      if (effects.contains(Effect.SHOW) && effects.contains(Effect.HIDE))
        errors.add("충돌: 표시/건너뜀 규칙이 동시에 일치합니다. 조건 범위를 분리해 주세요.");
      if (effects.contains(Effect.REQUIRE) && effects.contains(Effect.OPTIONAL))
        errors.add("충돌: 필수/선택 규칙이 동시에 일치합니다. 조건 범위를 분리해 주세요.");
      if (applied.stream().filter(a -> a.effect() == Effect.ALLOW)
          .map(a -> new TreeSet<>(list(a.choiceKeys()))).distinct().count() > 1)
        errors.add("충돌: 서로 다른 보기/입력묶음 표시 규칙이 동시에 적용됩니다. 선택지 또는 숫자 구간을 분리해 주세요.");
      if (applied.stream().filter(a -> a.effect() == Effect.RENAME)
          .map(Action::questionText).distinct().count() > 1)
        errors.add("충돌: 서로 다른 질문변경 규칙이 동시에 적용됩니다. 조건 범위를 분리해 주세요.");
      if (visible && q.requireRule() && matched.isEmpty())
        errors.add("일치하는 경우의 수가 없습니다. 조건 범위 또는 기본 동작을 확인해 주세요.");
      boolean hasNumericBranch = q.control() == Control.NUMBER && plan.numericBranches.contains(q.key());
      if (visible && hasNumericBranch && !effects.contains(Effect.ALLOW)) {
        String sources = list(process.rules()).stream()
            .filter(r -> r.actions().stream().anyMatch(a -> q.key().equals(a.targetKey()) && a.effect() == Effect.ALLOW))
            .flatMap(r -> r.conditions().stream()).map(Condition::groupKey).distinct()
            .map(k -> process.questions().stream().filter(x -> k.equals(x.key())).findFirst().map(ProductStudioEngine::label).orElse(k))
            .collect(Collectors.joining(" / "));
        errors.add("의존성 충돌: [" + sources + "]에 따라 숫자 입력묶음이 결정되지만 현재 경로에 표시할 묶음이 없습니다. "
            + "선행 선택/숫자 질문의 생략을 해제하거나 이 질문도 생략하고, 모든 선택지와 숫자 범위에 필드 분기를 연결해 주세요.");
      }
      if (!visible && !q.fixed()) hidden.add(q.key());
      List<Field> shownFields = list(q.fields()).stream().filter(f -> allowed.contains(f.key())).toList();
      if (q.control() == Control.NUMBER) for (Field f : list(q.fields()))
        if (!allowed.contains(f.key())) hiddenFields.add(q.key() + ":" + f.key());
      if (visible && q.control() == Control.NUMBER) try {
        uniqueLabels(shownFields.stream().map(Field::labels).toList(), "동시에 표시되는 입력 필드");
      } catch (IllegalArgumentException ex) { errors.add("충돌: " + ex.getMessage() + " 각 가격 묶음이 분기별로 하나씩 나오도록 연결해 주세요."); }
      if (visible && process.diagrams().containsKey(q.key())) shownFields = ProductDiagramEngine.countFields(
          process.diagrams().get(q.key()), shownFields, normalized, hiddenFields);
      ProductStudioConstraints.Projection projection = ProductStudioConstraints.project(
          process, q, shownFields, normalized, visited, visible || q.fixed(), hidden, hiddenFields);
      errors.addAll(projection.errors());
      String renamed = applied.stream().filter(a -> a.effect() == Effect.RENAME)
          .map(Action::questionText).findFirst().orElse(q.question());
      Question shown = new Question(q.key(), q.groupId(), q.labels(), q.control(), q.fixed(),
          q.visible(), q.required(), q.requireRule(), renamed, q.guide(), q.choices(),
          projection.fields(), q.assetIds(), q.numberCases(), q.preset(), q.helpDisplay());
      Answer submittedDiagram = map(submitted).get(q.key());
      boolean skippedDiagram = !required && blank(submittedDiagram) && (submittedDiagram == null || submittedDiagram.diagram() == null);
      // Capture constraints before answer-required errors. A blank probe is not a rejected answer.
      if (probeErrors != null) probeErrors.configuration.addAll(errors);
      if (visible && !skippedDiagram && process.diagrams().containsKey(q.key())) {
        var config=process.diagrams().get(q.key());
        // Probe diagnostics perform the full check with the original answer path.
        // At actual submission a valid placement is itself proof of feasibility.
        try {
          boolean provenOrChecking=probeErrors!=null || submittedDiagram!=null&&submittedDiagram.diagram()!=null;
          errors.addAll(ProductDiagramEngine.path(config,projection.fields(),normalized,hiddenFields,
              provenOrChecking?null:new ArrayList<>(),projection.sums()));
        } catch(FillCoverage.Pending ex){errors.add(ex.getMessage());}
      }
      Answer clean = empty();
      if (visible || q.fixed()) {
        if (choice(q.control()) && allowed.isEmpty()) {
          String reason = "선택 가능한 보기가 없습니다.";
          errors.add(reason);
          if (probeErrors != null) probeErrors.configuration.add(reason);
        }
        Answer raw = q.preset() != null && q.fixed() ? q.preset() : map(submitted).getOrDefault(q.key(), empty());
        if (raw == null) raw = empty();
        if (choice(q.control())) {
          List<String> selected = list(raw.choices()).stream().filter(allowed::contains).distinct().toList();
          if (q.control() == Control.RADIO && selected.size() > 1) { errors.add("하나만 선택해 주세요."); selected = List.of(); }
          if (q.control() == Control.CHECKBOX) {
            for (Choice c : list(q.choices())) if (selected.contains(c.key()) &&
                list(c.excludes()).stream().anyMatch(selected::contains))
              errors.add(c.labels().customer() + ": 함께 선택할 수 없는 보기가 포함되어 있습니다.");
          }
          clean = new Answer(selected, Map.of());
          if (ProductStudioArithmetic.numeric(q) && selected.size() == 1) {
            try {
              String selectedKey = selected.get(0);
              Choice selectedChoice = q.choices().stream().filter(c -> c.key().equals(selectedKey)).findFirst().orElseThrow();
              BigDecimal value = ProductStudioArithmetic.evaluate(selectedChoice.numericValue().expression(), normalized);
              if (value.signum() < 0) throw new IllegalArgumentException("계산용 숫자값은 0 이상이어야 합니다.");
              clean = new Answer(selected, Map.of(ProductStudioArithmetic.VALUE, value));
              allowed.add(ProductStudioArithmetic.VALUE);
            } catch (IllegalArgumentException ex) {
              String reason = "의존성 충돌: " + ex.getMessage();
              errors.add(reason);
              if (probeErrors != null) probeErrors.arithmetic = reason;
            }
          }
          if (required && selected.isEmpty()) errors.add("보기를 선택해 주세요.");
        } else {
          Map<String, Object> values = new LinkedHashMap<>();
          if (q.control() == Control.NUMBER && !map(submitted).containsKey(q.key()) && !q.fixed()) {
            Map<String,Object> defaults = new LinkedHashMap<>();
            for (Field f : projection.fields()) if (f.useDefault()) defaults.put(f.key(), f.placeholder());
            raw = new Answer(List.of(), defaults);
          }
          boolean diagramRejected = false;
          if (process.diagrams().containsKey(q.key()) && !skippedDiagram && (verifyDiagrams || raw.diagram() != null)) {
            try { raw = ProductDiagramEngine.answer(process, q, projection.fields(), normalized, raw, hiddenFields); }
            catch (IllegalArgumentException ex) { errors.add(ex.getMessage()); raw = empty(); diagramRejected = true; }
          }
          raw = ProductStudioConstraints.completePair(projection.sums(), raw);
          for (Field f : projection.fields()) {
            Object value = map(raw.fields()).get(f.key());
            if (absent(value)) {
              if (required && f.required() && !diagramRejected) errors.add(f.labels().customer() + ": 입력해 주세요.");
              continue;
            }
            String error = valueError(q.control(), f, value);
            if (error != null) errors.add(f.labels().customer() + ": " + error);
            else values.put(f.key(), q.control() == Control.NUMBER ? number(value) : value);
          }
          clean = new Answer(List.of(), values, errors.isEmpty() ? raw.diagram() : null);
          if (!diagramRejected) errors.addAll(ProductStudioConstraints.sumErrors(projection.sums(), clean, required));
        }
        // Only normalized, valid values can drive following rules. Invalid and hidden values never persist.
        if (errors.isEmpty()) { normalized.put(q.key(), clean); visited.add(q.key()); }
      }
      for (String e : errors) allErrors.add(label(q) + ": " + e);
      List<String> notices = new ArrayList<>(ProductStudioConstraints.notices(process, shown, clean, visible || q.fixed()));
      if (visible) notices.addAll(ProductStudioConstraints.sumHints(projection.sums(), projection.fields()));
      states.add(new QuestionState(shown, visible, required, List.copyOf(allowed), clean,
          List.copyOf(errors), matched.stream().map(Rule::key).toList(), List.copyOf(notices)));
    }
    return new Evaluation(List.copyOf(states), normalized, List.copyOf(allErrors), allErrors.isEmpty());
  }

  private static boolean matches(Rule r, Map<String, Answer> answers, Set<String> visited,
      Set<String> hiddenFields) {
    // Hidden/invalid sources never match, including NE and ABSENT. A valid OR branch is sufficient.
    if ("ANY".equals(r.match()))
      return r.conditions().stream()
          .filter(c -> visited.contains(c.groupKey()) && !hiddenFields.contains(c.groupKey() + ":" + c.fieldKey()))
          .anyMatch(c -> matches(c, answers.get(c.groupKey())));
    if (r.conditions().stream().anyMatch(c -> !visited.contains(c.groupKey())
        || hiddenFields.contains(c.groupKey() + ":" + c.fieldKey()))) return false;
    return r.conditions().stream().allMatch(c -> matches(c, answers.get(c.groupKey())));
  }

  static boolean matches(Condition c, Answer answer) {
    if (answer == null) return false;
    Object value =
        text(c.fieldKey()).isBlank()
            ? list(answer.choices())
            : map(answer.fields()).get(c.fieldKey());
    if (c.operator() == Operator.PRESENT) return !absent(value);
    if (c.operator() == Operator.ABSENT) return absent(value);
    if (absent(value)) return false;
    if (text(c.fieldKey()).isBlank()) {
      boolean equal = list(answer.choices()).stream().anyMatch(list(c.choiceKeys())::contains);
      return c.operator() == Operator.EQ ? equal : !equal;
    }
    if (c.lower() != null) {
      BigDecimal n;
      try {
        n = number(value);
      } catch (RuntimeException e) {
        return false;
      }
      int cmp = n.compareTo(c.lower());
      return switch (c.operator()) {
        case EQ -> cmp == 0;
        case NE -> cmp != 0;
        case GT -> cmp > 0;
        case GE -> cmp >= 0;
        case LT -> cmp < 0;
        case LE -> cmp <= 0;
        case RANGE ->
            (c.lowerInclusive() ? cmp >= 0 : cmp > 0)
                && (c.upperInclusive() ? n.compareTo(c.upper()) <= 0 : n.compareTo(c.upper()) < 0);
        default -> false;
      };
    }
    boolean equal = String.valueOf(value).equals(text(c.text()));
    return c.operator() == Operator.EQ ? equal : !equal;
  }

  private static boolean absent(Object value) {
    return value == null
        || value instanceof String s && s.isBlank()
        || value instanceof Collection<?> c && c.isEmpty();
  }

  public static BigDecimal number(Object value) {
    if (!(value instanceof Number) && !(value instanceof String))
      throw new IllegalArgumentException("숫자가 아닙니다.");
    String s = String.valueOf(value);
    if (s.length() > 40) throw new IllegalArgumentException("숫자 길이가 너무 깁니다.");
    return new BigDecimal(s);
  }

  public static String valueError(Control control, Field f, Object value) {
    try {
      if (control == Control.NUMBER) {
        BigDecimal n = number(value), step = f.step() == null ? BigDecimal.ONE : f.step();
        if (n.scale() > 3 || n.abs().compareTo(new BigDecimal("1000000000")) > 0)
          return "±10억 이하, 소수 셋째 자리까지 입력해 주세요.";
        if (!f.allowNegative() && n.signum() < 0) return "음수를 입력할 수 없습니다.";
        if (f.min() != null && n.compareTo(f.min()) < 0) return "최소 " + f.min() + " 이상이어야 합니다.";
        if (f.max() != null && n.compareTo(f.max()) > 0) return "최대 " + f.max() + " 이하여야 합니다.";
        if (n.subtract(f.min() == null ? BigDecimal.ZERO : f.min()).remainder(step).signum() != 0)
          return step + " 간격으로 입력해 주세요.";
      } else if (control == Control.FILE) {
        if (!(value instanceof List<?> files)) return "파일 목록이 올바르지 않습니다.";
        if (files.size() < (f.minFiles() == null ? 0 : f.minFiles()) || files.size() > f.maxFiles())
          return "파일 개수를 확인해 주세요.";
      } else {
        if (!(value instanceof String s)) return "문자 형식으로 입력해 주세요.";
        int len = s.codePointCount(0, s.length());
        if (len < (f.minLength() == null ? 0 : f.minLength())
            || len > (f.maxLength() == null ? 500 : f.maxLength())) return "허용 문자 길이를 확인해 주세요.";
        String format = f.format() == null ? "ANY" : f.format();
        if ("EMAIL".equals(format) && !s.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
          return "이메일 형식으로 입력해 주세요.";
        if ("PHONE".equals(format) && !s.matches("[+0-9() -]{7,30}")) return "전화번호 형식으로 입력해 주세요.";
        if ("ALPHANUMERIC".equals(format) && !s.matches("[A-Za-z0-9_-]+"))
          return "영문·숫자·밑줄·하이픈만 가능합니다.";
      }
      return null;
    } catch (RuntimeException e) {
      return "입력값 형식을 확인해 주세요.";
    }
  }

  public static List<Issue> questionStructure(Question q) {
    if(q==null)return List.of(new Issue("ERROR","QUESTION","질문","질문 정보를 입력해 주세요."));
    List<Choice> choices=list(q.choices()).stream().map(c -> c==null?null:new Choice(c.key(),c.labels(),c.namePart(),c.assetIds(),c.guide(),c.helpDisplay(),null,c.excludes(),c.badge())).toList();
    Question shape=new Question(q.key(),q.groupId(),q.labels(),q.control(),q.fixed(),q.visible(),q.required(),q.requireRule(),q.question(),q.guide(),choices,q.fields(),q.assetIds(),q.numberCases(),q.preset(),q.helpDisplay());
    List<Issue> issues=new ArrayList<>(structure(new Process(2,List.of(shape),List.of())));
    if(issues.isEmpty())issues.addAll(ProductStudioArithmetic.localStructure(q));
    return issues;
  }

  public static Validation validate(Process process, Map<String, Answer> fixed) {
    return validate(process, fixed, Set.of());
  }

  /** Observe the same reachable input states used by process validation. */
  public static Validation validateWithObserver(Process process, Map<String, Answer> fixed,
      java.util.function.BiConsumer<QuestionState, Map<String, Answer>> observer) {
    return validate(process, fixed, Set.of(), observer);
  }

  /** Composition planning only: unfinished questions may be targets, never unknown sources.
   * This does not authorize publication or create placeholder answers. */
  static Validation validateCompositionDraft(Process process, Map<String, Answer> fixed, Set<String> pending) {
    return validate(process, fixed, Set.copyOf(pending));
  }

  private static Validation validate(Process process, Map<String, Answer> fixed, Set<String> pending) {
    return validate(process, fixed, pending, null);
  }

  private static Validation validate(Process process, Map<String, Answer> fixed, Set<String> pending,
      java.util.function.BiConsumer<QuestionState, Map<String, Answer>> observer) {
    List<Issue> issues = structure(process, pending);
    if (!pending.isEmpty()) {
      Set<String> known = list(process.questions()).stream().map(Question::key).collect(Collectors.toSet());
      if (!known.containsAll(pending)) issue(issues, "ERROR", "SCHEMA", "미설정 질문", "현재 프로세스에 없는 미설정 질문입니다.");
      for (Question q : list(process.questions())) if (pending.contains(q.key())
          && (q.fixed() || (choice(q.control()) ? !list(q.choices()).isEmpty() : !list(q.fields()).isEmpty())))
        issue(issues, "ERROR", "SCHEMA", label(q), "미설정 질문으로 생략할 수 없는 설정입니다.");
      for (Rule r : list(process.rules())) for (Condition c : list(r.conditions())) if (pending.contains(c.groupKey()))
        issue(issues, "ERROR", "COMPOSITION_PENDING_SOURCE", r.name(),
            "분기 [" + r.name() + "]는 미설정 질문 [" + process.questions().stream().filter(q -> c.groupKey().equals(q.key()))
                .findFirst().map(ProductStudioEngine::label).orElse(c.groupKey())
                + "]을 조건 원본으로 사용합니다. 비규격 프로세스에서 해당 질문을 먼저 설정해 주세요.", c.groupKey());
      for (InputLimit limit : list(process.inputLimits())) {
        boolean sourcePending = limit.sourceKey() != null && pending.contains(limit.sourceKey()) || list(limit.cases()).stream()
            .flatMap(c -> list(c.conditions()).stream()).anyMatch(c -> pending.contains(c.groupKey()));
        if (sourcePending) issue(issues, "ERROR", "COMPOSITION_PENDING_SOURCE", limit.name(),
            "입력제한 [" + limit.name() + "]의 원본 질문이 미설정 상태입니다. 비규격 프로세스에서 먼저 설정해 주세요.");
      }
    }
    if (!issues.isEmpty()) return new Validation(false, false, 0, issues);
    issues.addAll(validateNumberCases(process));
    issues.addAll(ProductStudioConstraints.coverage(process));
    if (!issues.isEmpty()) return new Validation(false, false, 0, issues);
    // Expression ranges are refined below instead of treating interval overestimates as user errors.
    Probe probe;
    try { probe = new Probe(process, fixed, issues, pending, observer); }
    catch(FillCoverage.Pending ex){
      issues.add(new Issue("ERROR","LIMIT","도면",ex.getMessage()));
      return new Validation(false,false,0,List.copyOf(issues));
    }
    catch (ValidationRefinement.Incomplete e) {
      issues.add(0,e.issue);
      return new Validation(false,false,0,List.copyOf(issues));
    }
    try { probe.walk(0, new LinkedHashMap<>(map(fixed))); }
    catch(FillCoverage.Pending incomplete){probe.stop(process.questions().size(),incomplete.getMessage());}
    // Validity never depends on display capacity or grouping.
    if (Thread.currentThread().isInterrupted() && probe.exhaustive) probe.stop(process.questions().size(),"검사 요청이 중단되었습니다.");
    if (probe.exhaustive && probe.leaves==0 && !probe.diagnostics.failed())
      probe.stop(process.questions().size(),"마지막 질문까지 완료된 경로가 없습니다.");
    boolean failed = !probe.exhaustive || probe.diagnostics.failed();
    if (!probe.exhaustive)
      issues.add(0, new Issue("ERROR", "LIMIT", "검증 범위", probe.limitMessage));
    probe.diagnostics.appendTo(issues);
    // Preserve range reviews when refinement still left suspect regions without a reachable witness.
    if (!failed && probe.sampling != process) issues.addAll(ProductStudioArithmetic.advisories(process));
    for (Rule r : list(process.rules()))
      if (probe.exhaustive && !probe.hitRules.contains(r.key()))
        issue(issues, "ERROR", "UNREACHABLE_RULE", r.name(), "허용된 입력 범위에서 이 규칙에 도달하지 못했습니다. 조건 질문 "
            +r.conditions().stream().map(c -> label(probe.originals.get(c.groupKey()))).distinct().collect(Collectors.joining(", "))
            +" · 대상 "+r.actions().stream().map(a -> label(probe.originals.get(a.targetKey()))).distinct().collect(Collectors.joining(", ")),
            r.actions().isEmpty() ? null : r.actions().get(0).targetKey());
    for (Question q : process.questions())
      if (probe.exhaustive && !q.fixed() && !probe.visibleQuestions.contains(q.key()))
        issue(issues, "WARNING", "UNREACHABLE_QUESTION", label(q),
            "이 질문이 표시되는 경로를 찾지 못했습니다. ‘" + label(q) + "’의 기본 표시 여부와 이 질문을 대상으로 하는 표시(SHOW) 분기를 확인하세요. "
                + (list(process.rules()).stream().flatMap(r -> list(r.actions()).stream()).noneMatch(a -> q.key().equals(a.targetKey()) && a.effect() == Effect.SHOW)
                    ? "이 질문을 표시하는 분기가 없습니다. 앞 질문을 표시하는 연결만으로 뒤의 숫자 입력이 자동 표시되지는 않습니다."
                    : "표시 분기의 앞 답변과 추가 조건을 실제로 만족할 수 있는지 확인해 주세요."), q.key());
    return new Validation(
        !failed && issues.stream().noneMatch(i -> i.severity().equals("ERROR")),
        probe.exhaustive,
        probe.leaves,
        List.copyOf(issues));
  }

  private static final class Probe {
    final Process process;
    final Map<String, Answer> fixed;
    final List<Issue> issues;
    final Set<String> hitRules = new HashSet<>(), visibleQuestions = new HashSet<>();
    final Set<String> pending;
    final BranchDiagnostics diagnostics;
    final RuleIndex plan;
    final Process sampling;
    record SampleKey(Question question, boolean required, List<String> allowed) {}
    final Map<SampleKey,List<Answer>> samplesByState = new HashMap<>();
    int cachedAnswers;
    final java.util.function.BiConsumer<QuestionState, Map<String, Answer>> observer;
    // A later question can distinguish earlier histories only through its rule,
    // input-limit or arithmetic sources. Binding diagnostics need one witness per visible bundle.
    final Map<String, Integer> lastUse = new HashMap<>();
    // Future evaluation reads normalized answers, visibility/validity and hidden field keys.
    // Past rule names and UI labels cannot distinguish future states.
    record SourceState(String key, boolean visible, boolean valid, List<String> fields, Answer answer) {}
    final Map<Integer, Set<List<SourceState>>> seen = new HashMap<>();
    final Map<String,Question> originals = new HashMap<>();
    long visits, attempts, leaves;
    String limitMessage;
    boolean exhaustive = true;

    Probe(Process p, Map<String, Answer> f, List<Issue> issueList, Set<String> pending,
        java.util.function.BiConsumer<QuestionState, Map<String, Answer>> observer) {
      process = p;
      diagnostics = new BranchDiagnostics(p);
      plan = new RuleIndex(p);
      sampling = ValidationRefinement.sampling(p,diagnostics.gaps);
      p.questions().forEach(q -> originals.put(q.key(),q));
      fixed = map(f);
      issues = issueList;
      this.pending = pending;
      this.observer = observer;
      for (int i = 0; i < p.questions().size(); i++) {
        Question target = p.questions().get(i);
        final int index = i;
        java.util.function.Consumer<String> use = key -> lastUse.merge(key, index, Math::max);
        for (Rule rule : list(p.rules()))
          if (list(rule.actions()).stream().anyMatch(a -> target.key().equals(a.targetKey())))
            list(rule.conditions()).forEach(c -> use.accept(c.groupKey()));
        for (InputLimit limit : list(p.inputLimits())) if (target.key().equals(limit.targetKey())) {
          if (limit.sourceKey() != null) use.accept(limit.sourceKey());
          ProductStudioArithmetic.references(limit.equalTo()).forEach(t -> use.accept(t.groupKey()));
          list(limit.cases()).forEach(c -> list(c.conditions()).forEach(v -> use.accept(v.groupKey())));
        }
        var diagram = p.diagrams().get(target.key());
        if (diagram != null) {
          ProductDiagramEngine.references(diagram).forEach(ref -> use.accept(ref.questionKey()));
          diagram.variants().forEach(v -> list(v.conditions()).forEach(c -> use.accept(c.groupKey())));
        }
        for (Choice choice : list(target.choices())) if (choice.numericValue() != null)
          ProductStudioArithmetic.references(choice.numericValue().expression()).forEach(t -> use.accept(t.groupKey()));
      }
    }

    void stop(int index,String reason) {
      exhaustive=false;
      String at=index<process.questions().size()?"질문 "+(index+1)+"/"+process.questions().size()+" ["+label(process.questions().get(index))+"]":"최종 경로";
      limitMessage=at+": "+reason+" 확인한 서로 다른 상태 "+String.format("%,d",Math.min(visits,MAX_VALIDATION_VISITS))
          +"개 / 탐색 "+String.format("%,d",attempts)+"회. 전체 검증이 완료되지 않아 등록완료는 차단됩니다. 이 질문을 참조하는 조건의 중복이나 독립적으로 분리할 수 있는 입력 묶음을 확인해 주세요.";
    }

    void walk(int index, Map<String, Answer> answers) {
      walk(index, answers, new Evaluation(List.of(), Map.of(), List.of(), true));
    }
    private void walk(int index, Map<String, Answer> answers, Evaluation before) {
      if (Thread.currentThread().isInterrupted()) { stop(index, "검사 요청이 중단되었습니다."); return; }
      if (++attempts > MAX_VALIDATION_ATTEMPTS) {
        stop(index,"전체 경로 탐색 요청 "+String.format("%,d",MAX_VALIDATION_ATTEMPTS)+"회 한도에 도달했습니다.");return;
      }
      if (index == process.questions().size()) {
        leaves++;
        return;
      }
      {
        List<SourceState> relevant = before.questions().stream()
            .filter(row -> lastUse.getOrDefault(row.question().key(), -1) >= index)
            .map(row -> new SourceState(row.question().key(),row.visible(),row.errors().isEmpty(),
                row.question().fields().stream().map(Field::key).toList(),row.answer())).toList();
        if (!seen.computeIfAbsent(index, ignored -> new HashSet<>()).add(relevant)) return;
      }
      if (++visits > MAX_VALIDATION_VISITS) {
        stop(index,"서로 다른 검증 상태 "+String.format("%,d",MAX_VALIDATION_VISITS)+"개 한도에 도달했습니다.");return;
      }
      if ((visits & 511) == 1) ValidationProgress.update("질문 분기 검사", visits, 0, 0);
      ProbeErrors probeErrors = new ProbeErrors();
      Evaluation evaluation = evaluateRange(process, answers, index+1, false, before, probeErrors, plan);
      List<String> configErrors = probeErrors.configuration;
      QuestionState state = evaluation.questions().get(index);
      Question q = state.question();
      hitRules.addAll(state.matchedRules());
      for (String error : new LinkedHashSet<>(configErrors))
        if (!(pending.contains(q.key()) && "선택 가능한 보기가 없습니다.".equals(error)))
          diagnostics.record(state, "PATH", error, answers);
      if (q.fixed() && !state.errors().isEmpty())
        diagnostics.record(state, "FIXED", "고정 사양을 확인해 주세요. " + state.errors(), answers);
      if (!state.visible()) {
        walk(index + 1, answers, evaluation);
        return;
      }
      visibleQuestions.add(q.key());
      if (pending.contains(q.key())) {
        // No later condition can depend on this unanswered question (checked above).
        // Its visibility, rule conflicts and rule reachability were still inspected.
        walk(index + 1, answers, evaluation);
        return;
      }
      if (q.fixed()) {
        walk(index + 1, answers, evaluation);
        return;
      }
      Set<String> hidden = evaluation.questions().stream().filter(s -> !s.visible())
          .map(s -> s.question().key()).collect(Collectors.toSet());
      Set<String> hiddenFields = new HashSet<>();
      for (QuestionState evaluated : evaluation.questions()) {
        Question original = originals.get(evaluated.question().key());
        Set<String> shownKeys = evaluated.question().fields().stream().map(Field::key).collect(Collectors.toSet());
        for (Field f : list(original.fields())) if (!shownKeys.contains(f.key()))
          hiddenFields.add(original.key() + ":" + f.key());
      }
      ProductStudioConstraints.Projection limits = ProductStudioConstraints.project(process, q,
          q.fields(), evaluation.answers(), evaluation.answers().keySet(), state.visible(), hidden, hiddenFields);
      boolean diagramFailed = diagnostics.diagram(state, before.answers(), hiddenFields, answers,limits.sums());
      if (q.control() == Control.NUMBER && q.fields().stream().anyMatch(Field::useDefault)) {
        Map<String,Object> defaults = new LinkedHashMap<>();
        for (Field f : q.fields()) if (f.useDefault()) defaults.put(f.key(),f.placeholder());
        var filled = ProductStudioConstraints.completePair(limits.sums(),new Answer(List.of(),defaults));
        for (Field f : q.fields()) if (filled.fields().containsKey(f.key())) {
          String error = valueError(Control.NUMBER,f,filled.fields().get(f.key()));
          if (error != null) diagnostics.record(state,"DEFAULT", f.labels().customer()+" 기본값 "+f.placeholder()+" · "+error, answers);
        }
        for (var bound : limits.sums()) if (filled.fields().keySet().containsAll(bound.limit().fieldKeys()))
          for (String error : ProductStudioConstraints.sumErrors(List.of(bound),filled,false))
            diagnostics.record(state,"DEFAULT_SUM","기본값 · "+error,answers);
      }
      List<Answer> samples;
      if (!limits.sums().isEmpty()) {
        samples = ProductStudioConstraints.sumSamples(q,state.required(),sampling,limits.sums());
      } else {
        SampleKey key = new SampleKey(q,state.required(),state.allowed());
        samples = samplesByState.get(key);
        if (samples == null) {
          samples = samples(q,state.required(),state.allowed(),sampling);
          if (samplesByState.size()<256 && samples.size()+cachedAnswers<=8192) {
            samplesByState.put(key,List.copyOf(samples));
            cachedAnswers += samples.size();
          }
        }
      }
      if (samples.size() > MAX_SCENARIOS) {
        stop(index,"이 질문의 대표 입력 조합이 "+String.format("%,d",MAX_SCENARIOS)+"개를 초과했습니다. 선택지 조건·제외 조합 또는 함께 묶인 숫자 필드를 확인해 주세요.");return;
      }
      boolean hasValid = false;
      Set<String> rejected = new LinkedHashSet<>();
      boolean numericFailure = false;
      for (Answer a : samples) {
        Map<String, Answer> next = new LinkedHashMap<>(answers);
        next.put(q.key(), a);
        ProbeErrors sampleErrors = ProductStudioArithmetic.numeric(q) ? new ProbeErrors() : null;
        Evaluation branch = evaluateRange(process,next,index+1,false,before,sampleErrors,plan);
        QuestionState tested = branch.questions().get(index);
        if (sampleErrors != null && sampleErrors.arithmetic != null) {
          numericFailure = true;
          diagnostics.numeric(state, a, sampleErrors.arithmetic, next);
        }
        if (!tested.errors().isEmpty()) rejected.addAll(tested.errors());
        if (tested.errors().isEmpty()) {
          hasValid = true;
          if (observer != null) observer.accept(tested, next);
          walk(index + 1, next, branch);
        }
        if (!exhaustive) return;
      }
      if (!hasValid && !diagramFailed && configErrors.isEmpty() && !numericFailure) {
        String reason = rejected.isEmpty() ? "검증 가능한 입력 조합이 없습니다." : String.join(" / ", rejected);
        if (!limits.sums().isEmpty()) reason += " · 적용 합계 " + limits.sums().stream()
            .map(x -> "["+x.limit().name()+"] "+x.min()+"~"+x.max()).collect(Collectors.joining(", "));
        diagnostics.record(state, "EMPTY_DOMAIN", reason, answers);
      }
    }
  }

  static String example(Process process, Map<String, Answer> answers) {
    List<String> parts = new ArrayList<>();
    for (Question q : process.questions())
      if (answers.containsKey(q.key())) {
        Answer a = answers.get(q.key());
        String value = answerExample(q, a);
        parts.add(label(q) + ": " + value);
      }
    String s = String.join(" / ", parts);
    return s.length() > 400 ? s.substring(0, 400) + "…" : s;
  }

  static String answerExample(Question question, Answer answer) {
    if (answer == null || blank(answer)) return "미입력";
    if (choice(question.control())) return list(question.choices()).stream()
        .filter(c -> list(answer.choices()).contains(c.key())).map(c -> c.labels().management())
        .collect(Collectors.joining(" + "));
    return list(question.fields()).stream().filter(f -> map(answer.fields()).containsKey(f.key()))
        .map(f -> f.labels().management() + "=" + map(answer.fields()).get(f.key()))
        .collect(Collectors.joining(" / "));
  }

  static List<Condition> predicates(Process p) {
    List<Condition> all = new ArrayList<>();
    list(p.rules()).forEach(r -> all.addAll(list(r.conditions())));
    list(p.questions())
        .forEach(q -> list(q.numberCases()).forEach(c -> all.addAll(list(c.conditions()))));
    list(p.inputLimits()).forEach(l -> list(l.cases()).forEach(c -> all.addAll(list(c.conditions()))));
    list(p.notices()).forEach(n -> all.addAll(list(n.conditions())));
    p.diagrams().values().forEach(c -> c.variants().forEach(v -> all.addAll(list(v.conditions()))));
    return all;
  }

  public static List<Issue> validateNumberCases(Process process) {
    List<Issue> issues = new ArrayList<>();
    for (Question q : list(process.questions())) {
      if (list(q.numberCases()).isEmpty()) continue;
      try {
        require(q.control() == Control.NUMBER, "숫자 그룹만 범위조건을 등록할 수 있습니다.");
        require(q.numberCases().size() <= 100, "범위조건은 최대 100개입니다.");
        Set<String> keys = new HashSet<>();
        for (NumberCase row : q.numberCases()) {
          require(
              row != null
                  && !text(row.name()).isBlank()
                  && text(row.name()).length() <= 120
                  && text(row.key()).matches("[A-Za-z0-9_-]{1,80}")
                  && keys.add(row.key()),
              "범위조건 이름/value가 없거나 중복됩니다.");
          require(
              !list(row.conditions()).isEmpty() && row.conditions().size() <= 20,
              "조건식을 1~20개 등록해주세요.");
          require(text(row.guide()).length() <= 2000, "안내메시지는 2,000자 이하입니다.");
          for (Condition c : row.conditions()) {
            require(
                c != null
                    && q.key().equals(c.groupKey())
                    && q.fields().stream().anyMatch(f -> f.key().equals(c.fieldKey())),
                "이 질문에 속한 숫자 필드를 선택해주세요.");
            require(
                c.operator() != null
                    && Set.of(
                            Operator.EQ,
                            Operator.GT,
                            Operator.GE,
                            Operator.LT,
                            Operator.LE,
                            Operator.RANGE)
                        .contains(c.operator())
                    && c.lower() != null,
                "숫자 비교와 기준값을 입력해주세요.");
            require(
                c.operator() != Operator.RANGE
                    || c.upper() != null
                        && (c.lower().compareTo(c.upper()) < 0
                            || c.lower().compareTo(c.upper()) == 0
                                && c.lowerInclusive()
                                && c.upperInclusive()),
                "숫자 범위 시작/끝과 포함 여부를 확인해주세요.");
          }
        }
        List<Answer> samples = samples(q, true, List.of(), process);
        if (samples.size() > MAX_SCENARIOS) {
          issue(issues,"ERROR","LIMIT",label(q),"숫자 범위의 대표 조합이 "+MAX_SCENARIOS+
              "개를 초과해 검사를 완료하지 못했습니다. 같은 필드의 중복 경계와 서로 다른 필드를 함께 참조하는 조건을 확인하세요.",q.key());
          continue;
        }
        Set<String> hit = new HashSet<>();
        Map<List<String>,Integer> overlaps = new LinkedHashMap<>();
        Map<List<String>,String> witnesses = new HashMap<>();
        for (Answer answer : samples) {
          List<NumberCase> matches =
              q.numberCases().stream()
                  .filter(row -> row.conditions().stream().allMatch(c -> matches(c, answer)))
                  .toList();
          matches.forEach(row -> hit.add(row.key()));
          Map<Set<String>, List<NumberCase>> dimensions = matches.stream().collect(Collectors.groupingBy(
              row -> row.conditions().stream().map(Condition::fieldKey).collect(Collectors.toSet())));
          for (List<NumberCase> overlap : dimensions.values()) if (overlap.size() > 1) {
            var overlapKeys = overlap.stream().map(NumberCase::key).toList();
            overlaps.merge(overlapKeys,1,Integer::sum);
            witnesses.computeIfAbsent(overlapKeys,k -> answerExample(q,answer));
          }
        }
        for (var entry : overlaps.entrySet()) {
          String names = q.numberCases().stream().filter(row -> entry.getKey().contains(row.key()))
              .map(NumberCase::name).collect(Collectors.joining(" / "));
          String message = "범위 중복 · [" + names + "]에 동시에 일치합니다. 대표 입력 " + witnesses.get(entry.getKey())
              + ". 같은 필드의 이상·초과, 이하·미만 조건을 분리하세요.";
          if (issues.size() >= 200) issue(issues,"ERROR","NUMBER_CASE",label(q),message,q.key());
          else issues.add(new Issue("ERROR","NUMBER_CASE",label(q),message,q.key(),
              new BranchDetail(entry.getValue(),null,List.of(),null)));
        }
        for (NumberCase row : q.numberCases())
          if (!hit.contains(row.key())) issue(issues,"ERROR","NUMBER_CASE",label(q),
              "조건 [" + row.name() + "]을 만족하는 값이 입력 범위에 없습니다.",q.key());
      } catch (IllegalArgumentException ex) {
        issue(issues, "ERROR", "NUMBER_CASE", label(q), ex.getMessage(), q.key());
      }
    }
    return issues;
  }

  static List<Answer> samples(
      Question q, boolean required, List<String> allowed, Process p) {
    return samples(q, required, allowed, p, Set.of(), MAX_SCENARIOS);
  }

  static List<Answer> samples(Question q, boolean required, List<String> allowed, Process p,
      Set<String> exactFields, int numericCap) {
    List<Answer> result = new ArrayList<>();
    if (!required) result.add(empty());
    if (choice(q.control())) {
      List<Condition> predicates =
          predicates(p).stream().filter(c -> c.groupKey().equals(q.key())).toList();
      // Only predicate truth vectors can affect later questions. Equivalent values are checked
      // once.
      Map<String, Answer> projected = new LinkedHashMap<>();
      if (!required) projected.put(signature(predicates, empty()), empty());
      if (q.control() == Control.RADIO) {
        for (String key : allowed) {
          Answer a = new Answer(List.of(key), Map.of());
          projected.putIfAbsent(ProductStudioArithmetic.numeric(q) ? key : signature(predicates, a), a);
        }
      } else {
        Map<String,Set<String>> blockers = new HashMap<>();
        for (Choice c : list(q.choices())) for (String other : list(c.excludes())) {
          blockers.computeIfAbsent(c.key(), k -> new TreeSet<>()).add(other);
          blockers.computeIfAbsent(other, k -> new TreeSet<>()).add(c.key());
        }
        Map<String, List<String>> optionClasses = new LinkedHashMap<>();
        for (String key : allowed) {
          Answer a = new Answer(List.of(key), Map.of());
          optionClasses.putIfAbsent(signature(predicates, a) + blockers.getOrDefault(key,Set.of()), List.of(key));
        }
        Map<String, Answer> combinations = new LinkedHashMap<>();
        combinations.put(signature(predicates, empty()), empty());
        for (List<String> group : optionClasses.values()) {
          List<Answer> previous = new ArrayList<>(combinations.values());
          for (Answer previousAnswer : previous) {
            if (previousAnswer.choices().stream().anyMatch(blockers.getOrDefault(group.get(0),Set.of())::contains)) continue;
            List<String> combined = new ArrayList<>(previousAnswer.choices());
            combined.addAll(group);
            Answer a = new Answer(combined, Map.of());
            Set<String> blocked = new TreeSet<>();
            for (String key : combined) blocked.addAll(blockers.getOrDefault(key, Set.of()));
            combinations.putIfAbsent(signature(predicates, a) + blocked, a);
            // Keep a non-empty representative even if there are no conditions.
            projected.putIfAbsent(signature(predicates, a), a);
          }
          if (combinations.size() > MAX_SCENARIOS)
            return Collections.nCopies(MAX_SCENARIOS + 1, empty());
        }
      }
      result.clear();
      result.addAll(projected.values());
      return result;
    }
    // Materialise only the small axes. Pricing walks the product lazily, under
    // its own visit and time budgets. Ordinary process validation keeps its cap.
    boolean pricingGrid = q.control()==Control.NUMBER && numericCap > MAX_SCENARIOS;
    int cap = pricingGrid ? numericCap : MAX_SCENARIOS;
    List<List<Object>> axes = new ArrayList<>();
    long count = 1;
    for (Field f : list(q.fields())) {
      boolean exact = q.control()==Control.NUMBER && exactFields.contains(q.key()+":"+f.key());
      List<Object> domain;
      boolean optional = !required || !f.required();
      if (exact) {
        BigDecimal step = f.step()==null ? BigDecimal.ONE : f.step();
        BigDecimal max = f.max()==null ? new BigDecimal("1000000000") : f.max();
        BigDecimal start = f.min()!=null ? f.min() : f.allowNegative()
            ? new BigDecimal("-1000000000").divideToIntegralValue(step).multiply(step) : BigDecimal.ZERO;
        BigDecimal span = max.subtract(start);
        if (span.compareTo(step.multiply(BigDecimal.valueOf(cap)))>=0)
          return Collections.nCopies(cap + 1, empty());
        int size = span.signum()<0 ? 0 : span.divideToIntegralValue(step).intValueExact()+1;
        domain = new AbstractList<>() {
          public int size() { return size + (optional ? 1 : 0); }
          public Object get(int index) {
            Objects.checkIndex(index,size());
            return index==size ? null : start.add(step.multiply(BigDecimal.valueOf(index)));
          }
        };
      } else domain = domain(q, f, p);
      if (!exact && q.control() == Control.NUMBER && ProductStudioArithmetic.references(p, q.key(), f.key())
          && f.min() != null && f.max() != null) {
        BigDecimal step = f.step() == null ? BigDecimal.ONE : f.step();
        BigDecimal middle = f.max().subtract(f.min()).divide(step.multiply(new BigDecimal("2")), 0, RoundingMode.FLOOR)
            .multiply(step).add(f.min());
        if (!domain.contains(middle)) domain.add(middle);
      }
      if (!exact && optional) domain.add(null);
      List<Condition> predicates =
          predicates(p).stream()
              .filter(c -> q.key().equals(c.groupKey()) && f.key().equals(c.fieldKey()))
              .toList();
      Map<String, Object> projected = new LinkedHashMap<>();
      if (!exact) for (Object value : domain) {
        Answer a = value == null ? empty() : new Answer(List.of(), Map.of(f.key(), value));
        String signature = signature(predicates, a) + (ProductStudioArithmetic.references(p, q.key(), f.key()) ? ":" + value : "");
        if (!projected.containsKey(signature)) projected.put(signature, value);
      }
      if (!exact) domain = new ArrayList<>(projected.values());
      axes.add(domain);
      count *= domain.size();
      if (count > cap) return Collections.nCopies(cap+1,empty());
    }
    int total = (int) count;
    // The all-absent numeric answer is already in the product for optional questions.
    if (pricingGrid) result.clear();
    List<Answer> grid = new AbstractList<>() {
      public int size() { return total; }
      public Answer get(int index) {
        Objects.checkIndex(index,total);
        Map<String,Object> fields = new LinkedHashMap<>();
        int stride = total;
        for (int i=0;i<axes.size();i++) {
          List<Object> axis=axes.get(i);
          stride /= axis.size();
          Object v=axis.get((index / stride) % axis.size());
          if(v!=null) fields.put(q.fields().get(i).key(),v);
        }
        return new Answer(List.of(),fields);
      }
    };
    if (pricingGrid) return grid;
    result.addAll(grid);
    return result;
  }

  static String signature(List<Condition> predicates, Answer answer) {
    StringBuilder signature = new StringBuilder();
    for (Condition c : predicates) signature.append(matches(c, answer) ? '1' : '0');
    return signature.toString();
  }

  static List<Object> domain(Question q, Field f, Process p) {
    List<Condition> conditions =
        predicates(p).stream()
            .filter(c -> q.key().equals(c.groupKey()) && f.key().equals(c.fieldKey()))
            .toList();
    Set<Object> values = new LinkedHashSet<>();
    if (q.control() == Control.NUMBER) {
      BigDecimal lo =
          f.min() == null
              ? (f.allowNegative() ? new BigDecimal("-1000000000") : BigDecimal.ZERO)
              : f.min();
      BigDecimal hi = f.max() == null ? new BigDecimal("1000000000") : f.max();
      BigDecimal step = f.step() == null ? BigDecimal.ONE : f.step(),
          anchor = f.min() == null ? BigDecimal.ZERO : f.min();
      List<BigDecimal> edges = new ArrayList<>(List.of(lo, hi));
      for (Condition c : conditions) {
        if (c.lower() != null) edges.add(c.lower());
        if (c.upper() != null) edges.add(c.upper());
      }
      // Representatives adjacent to every predicate boundary cover each equivalence interval on the
      // input grid.
      for (BigDecimal edge : edges) {
        BigDecimal floor =
            edge.subtract(anchor).divide(step, 0, RoundingMode.FLOOR).multiply(step).add(anchor);
        for (BigDecimal n : List.of(floor.subtract(step), floor, floor.add(step)))
          if (valueError(Control.NUMBER, f, n) == null) values.add(n);
      }
    } else if (q.control() == Control.FILE) {
      int count = Math.max(f.required() ? 1 : 0, f.minFiles() == null ? 0 : f.minFiles());
      values.add(Collections.nCopies(Math.max(count, 1), "validation-file"));
    } else {
      for (Condition c : conditions) if (c.text() != null) values.add(c.text());
      String format = f.format() == null ? "ANY" : f.format();
      int min = f.minLength() == null ? 0 : f.minLength(),
          max = f.maxLength() == null ? 500 : f.maxLength();
      Set<String> constants =
          conditions.stream()
              .map(Condition::text)
              .filter(Objects::nonNull)
              .collect(Collectors.toSet());
      int length = Math.max(1, min);
      if (format.equals("EMAIL")) length = Math.max(5, min);
      if (format.equals("PHONE")) length = Math.max(7, min);
      if (length <= max && (!format.equals("PHONE") || length <= 30)) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-";
        long capacity = 1;
        for (int i = 0; i < length && capacity <= constants.size() + 1; i++) capacity *= 64;
        int attempts =
            format.equals("ALPHANUMERIC")
                ? (int) Math.min(capacity, constants.size() + 1)
                : constants.size() + 1;
        for (int index = 0; index < attempts; index++) {
          String candidate;
          if (format.equals("ALPHANUMERIC")) {
            char[] chars = new char[length];
            Arrays.fill(chars, 'A');
            int n = index;
            for (int i = length - 1; i >= 0 && n > 0; i--) {
              chars[i] = alphabet.charAt(n % 64);
              n /= 64;
            }
            candidate = new String(chars);
          } else if (format.equals("EMAIL"))
            candidate = String.valueOf((char) (0x4e00 + index)) + "a".repeat(length - 5) + "@b.c";
          else if (format.equals("PHONE"))
            candidate = String.format(Locale.ROOT, "%0" + length + "d", index);
          else candidate = String.valueOf((char) (0x4e00 + index)).repeat(length);
          if (valueError(q.control(), f, candidate) == null && !constants.contains(candidate)) {
            values.add(candidate);
            break;
          }
        }
      }
      values.removeIf(v -> valueError(q.control(), f, v) != null);
    }
    return new ArrayList<>(values);
  }
}
