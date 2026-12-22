package com.dev.HiddenBATHAuto.service.productmaster;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Ref;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;

/** One collector per traversal. Diagnostic keys are never used to prune traversal. */
final class BranchDiagnostics {
  private record Cause(String target, String code, String reason, List<String> rules) {}
  private static final class Finding {
    final String location, message, witness, source;
    final Set<String> choices = new LinkedHashSet<>();
    long count = 1;
    Finding(String location, String message, String witness, String source) {
      this.location = location;
      this.message = message;
      this.witness = witness;
      this.source = source;
    }
  }
  private final Process process;
  private final Map<String,Question> questions = new HashMap<>();
  private final Map<String,String> ruleNames = new HashMap<>();
  private final Map<Cause,Finding> groups = new LinkedHashMap<>();
  final Map<String,String> gaps=new HashMap<>();
  private long failures;
  BranchDiagnostics(Process process) {
    this.process = process;
    process.questions().forEach(q -> questions.put(q.key(), q));
    list(process.rules()).forEach(r -> ruleNames.put(r.key(),r.name()));
  }
  boolean failed() { return failures > 0; }

  void record(QuestionState state, String code, String error, Map<String,Answer> answers) {
    add(state, code, error, error, null, answers);
  }

  void numeric(QuestionState state, Answer answer, String error, Map<String,Answer> answers) {
    Question q = state.question();
    Choice selected = q.choices().stream().filter(c -> answer.choices().contains(c.key())).findFirst().orElseThrow();
    String message = error;
    String source = null;
    for (var t : ProductStudioArithmetic.references(selected.numericValue().expression())) {
      String id = "(" + t.groupKey()+" / "+t.fieldKey()+")";
      Question origin = questions.get(t.groupKey());
      if (origin == null || !message.contains(id)) continue;
      source = origin.key();
      String field = list(origin.fields()).stream().filter(f -> f.key().equals(t.fieldKey()))
          .map(f -> f.labels().customer()).findFirst().orElse("계산용 숫자");
      message = message.replace(id, "["+label(origin)+"] "+field);
    }
    String reason=source==null ? error+"/"+selected.key() : error;
    if(source==null){
      Set<String> origins=new LinkedHashSet<>();
      List<String> fields=new ArrayList<>();
      for(var t:ProductStudioArithmetic.references(selected.numericValue().expression())) {
        var origin=questions.get(t.groupKey());
        if(origin==null)continue;
        origins.add(origin.key());
        String field=origin.fields().stream().filter(f->f.key().equals(t.fieldKey())).map(f->f.labels().customer()).findFirst().orElse("입력");
        var input=answers.get(t.groupKey());
        fields.add("["+label(origin)+"] "+field+"="+(input==null?"미입력":map(input.fields()).get(t.fieldKey())));
      }
      if(!fields.isEmpty())message+=" · "+String.join(", ",new LinkedHashSet<>(fields));
      if(origins.size()==1)source=origins.iterator().next();
    }
    Finding f = add(state,"NUMERIC_CHOICE_PATH",reason,
        message,source,answers);
    if (f != null) f.choices.add(selected.labels().customer());
  }

  private Finding add(QuestionState state, String code, String reason, String message,
      String source, Map<String,Answer> answers) {
    failures++;
    var q = state.question();
    Cause key = new Cause(q.key(), code, reason, state.matchedRules());
    Finding found = groups.get(key);
    if (found != null) { found.count++; return found; }
    if (groups.size() >= 200) return null;
    if (!key.rules().isEmpty()) message += " · 적용 분기 " + key.rules().stream()
        .map(k -> "["+ruleNames.get(k)+"]").collect(Collectors.joining(", "));
    Finding created = new Finding(label(q),message,example(process,answers),source);
    groups.put(key,created);
    return created;
  }

  boolean diagram(QuestionState state, Map<String,Answer> normalized, Set<String> hidden,
      Map<String,Answer> answers,List<ProductStudioConstraints.Bound> sums) {
    var c = process.diagrams().get(state.question().key());
    if (c == null) return false;
    List<String> oversized = new ArrayList<>();
    var errors = ProductDiagramEngine.path(c,state.question().fields(),normalized,hidden,oversized,sums);
    if (errors.isEmpty()) return false;
    // path() stops at the first invalid axis. Report both against the same normalized prefix.
    boolean width = badAxis(state,"가로",c.width(),normalized,answers);
    boolean height = badAxis(state,"높이",c.height(),normalized,answers);
    if (!width && !height) for (String error : errors) {
      boolean fitError = !oversized.isEmpty() && error.startsWith("배치 영역 ");
      String reason = fitError ? oversized.toString() : error;
      if(error.startsWith("꽉 채우기 · ")) reason=error.replaceFirst("[0-9]+mm를","배치 영역을");
      String message = fitError ? "대표 입력 기준 · " + error : error;
      if (error.startsWith("꽉 채우기 · ")) {
        Ref ref=error.startsWith("꽉 채우기 · 가로")?c.width():c.height();
        Question origin=questions.get(ref.questionKey());
        if(origin!=null){
          for(Field field:list(origin.fields())) if(field.key().equals(ref.fieldKey()))
            message+=" 원본 ["+label(origin)+"] "+field.labels().customer()+" 입력 간격 "
                +(field.step()==null?BigDecimal.ONE:field.step())+"mm, 도면 보정 "+ref.offset()+"mm. 원본 허용 치수와 도형 크기 간격을 맞춰 주세요.";
          if(ref.equals(c.width()))message+=gaps.getOrDefault(state.question().key(),"");
          add(state,"DIAGRAM_PATH",reason,message,origin.key(),answers);
          continue;
        }
      }
      add(state,"DIAGRAM_PATH",reason,message,fitError && c.width().questionKey().equals(c.height().questionKey())
          ? c.width().questionKey() : null,answers);
    }
    return true;
  }

  private boolean badAxis(QuestionState state,String axis,Ref ref,Map<String,Answer> normalized,
      Map<String,Answer> answers) {
    try { ProductDiagramEngine.value(ref,normalized); return false; }
    catch (IllegalArgumentException failure) {
      Question q = questions.get(ref.questionKey());
      String field = q.fields().stream().filter(f -> ref.fieldKey().equals(f.key()))
          .map(f -> f.labels().customer()).findFirst().orElse("계산용 숫자");
      Answer a = normalized.get(q.key());
      Object raw = a == null ? null : map(a.fields()).get(ref.fieldKey());
      String reason = axis + "/" + ref.fieldKey();
      String message = "도면 " + axis + " · ["+label(q)+"] "+field+" · ";
      if (raw == null) {
        reason += "/missing";
        message += "참조값이 없습니다. 이 경로에서 원본 질문과 입력묶음을 먼저 표시하고 필수로 지정하거나 도면도 함께 건너뛰세요.";
      } else {
        try {
          BigDecimal n = new BigDecimal(raw.toString());
          BigDecimal adjusted = n.add(BigDecimal.valueOf(ref.offset()));
          reason += n.stripTrailingZeros().scale()>0 ? "/fraction" :
              n.signum()<=0 ? "/nonpositive" : n.compareTo(BigDecimal.valueOf(ProductDiagramEngine.MAX_SIZE))>0
              ? "/overflow" : adjusted.signum()<=0 ? "/offset-low" : "/offset-high";
          message += "대표 입력 "+n+"mm, 보정 "+ref.offset()+"mm, 계산 결과 "+adjusted+"mm. "
              + "원본과 보정 후 값 모두 1~1,000,000mm 정수여야 합니다. 원본 입력 범위·간격과 도면 가감값을 확인하세요.";
        } catch (NumberFormatException e) {
          reason += "/format";
          message += failure.getMessage();
        }
      }
      add(state,"DIAGRAM_AXIS",reason,message,q.key(),answers);
      return true;
    }
  }

  void appendTo(List<Issue> issues) {
    long displayed = 0;
    for (var entry : groups.entrySet()) {
      Cause k = entry.getKey();
      Finding f = entry.getValue();
      if (issues.size() >= 200) break;
      String message = f.choices.isEmpty() ? f.message : f.message + " · 영향받는 보기 " + String.join(", ", f.choices);
      issues.add(new Issue("ERROR",k.code(),f.location,message,k.target(),
          new BranchDetail(f.count,f.witness,k.rules(),f.source)));
      displayed += f.count;
    }
    if (displayed < failures) issues.add(new Issue("ERROR","BRANCH_OVERFLOW","검증 결과",
        "표시 한도를 넘어 추가 오류 "+(failures-displayed)+"건을 생략했습니다. 등록은 차단됩니다. 표시된 원인을 수정한 뒤 다시 검사하세요."));
  }
}
