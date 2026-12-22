package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import com.dev.HiddenBATHAuto.service.productmaster.ProductStudioArithmetic.Range;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Split on the real input lattice. Extra predicates guide sampling only, never visibility. */
final class ValidationRefinement {
  static final class Incomplete extends RuntimeException {
    private static final long serialVersionUID = 1L;
    final Issue issue;
    Incomplete(Question q,String context) {
      super(context);
      issue=new Issue("ERROR","LIMIT",label(q),context+" · 식의 안전 범위를 끝까지 확인하지 못했습니다. "
          +"검사 중단 여부와 원본 입력 범위, 간격 및 해당 선택지의 연동식을 확인하세요. 실제 계산 오류로 확정된 것은 아닙니다.",q.key());
    }
  }
  private record Axis(String group,String field,BigDecimal step,BigDecimal lo,BigDecimal hi) {
    long steps(){return hi.subtract(lo).divide(step,0,RoundingMode.FLOOR).longValueExact();}
  }
  private static final BigDecimal MAX=BigDecimal.valueOf(1_000_000_000);
  private final Map<String,Question> byKey=new HashMap<>();
  private final Set<Condition> extra=new LinkedHashSet<>();
  private final Set<List<?>> checked=new HashSet<>();
  private int visits;

  static Process sampling(Process p) {return sampling(p,new HashMap<>());}
  static Process sampling(Process p,Map<String,String> gaps) {
    var plan=new ValidationRefinement();
    for (var q:p.questions()) plan.byKey.put(q.key(),q);
    for (var q:p.questions()) for (Choice option:list(q.choices())) if (option.numericValue()!=null)
      plan.inspect(q,option.labels().customer(),option.numericValue().expression());
    for (InputLimit limit:list(p.inputLimits())) if(limit.equalTo()!=null)
      plan.inspect(plan.byKey.get(limit.targetKey()),limit.name(),limit.equalTo());
    for(var entry:p.diagrams().entrySet())if("FILL".equals(entry.getValue().mode()))plan.geometry(p,entry.getKey(),entry.getValue(),gaps);
    if(plan.extra.isEmpty())return p;
    var notices=new ArrayList<>(list(p.notices()));
    for(var c:plan.extra)notices.add(new InputNotice("PRECISION_"+notices.size(),c.groupKey(),c.fieldKey(),
        "validation","CONDITIONAL",List.of(c)));
    return new Process(p.schemaVersion(),p.questions(),p.rules(),p.inputLimits(),notices,p.confirmationMessage(),p.diagrams());
  }
  private void geometry(Process p,String target,com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Config d,Map<String,String> gaps){
    // Full-height strips reduce exactly to a one-dimensional minimum-count problem.
    boolean strips=d.variants().stream().allMatch(v->"REFERENCE".equals(v.height().mode())
        && d.height().equals(v.height().source())&&!"REFERENCE".equals(v.width().mode()));
    var widths=new LinkedHashSet<FillCoverage.Side>();
    boolean restricted=byKey.get(target).fields().stream().anyMatch(f->f.min()!=null&&f.min().signum()>0||f.max()!=null)
        ||list(p.inputLimits()).stream().anyMatch(l->target.equals(l.targetKey()));
    if(strips&&!restricted) for(var v:d.variants())if(list(v.conditions()).isEmpty())
      widths.add(FillCoverage.side(v.width(),v.sizeStep(),"FIXED".equals(v.width().mode())?v.width().value():0));
    var refs=strips?List.of(d.width()):ProductDiagramEngine.references(d);
    for(var ref:new LinkedHashSet<>(refs)){
      Question q=byKey.get(ref.questionKey());
      if(q==null||q.fixed())continue;
      for(Field f:q.fields())if(f.key().equals(ref.fieldKey())){
        BigDecimal step=f.step()==null?BigDecimal.ONE:f.step();
        BigDecimal start=f.min()==null?BigDecimal.ZERO:f.min();
        BigDecimal upper=(f.max()==null?MAX:f.max()).min(BigDecimal.valueOf(1000000));
        if(start.signum()<0||upper.compareTo(start)<0||step.signum()<=0)continue;
        int end=upper.intValue()+ref.offset();
        if(end<=0||end>1000000)continue; // endpoint checks report invalid dimensions
        int[] dp=widths.isEmpty()?null:FillCoverage.counts(widths,end);
        // All unconditional strip widths are tested. Replay the first impossible
        // length per predicate class; one witness already disproves that class.
        Set<String> witnessed=new HashSet<>();
        var predicates=ProductStudioEngine.predicates(p).stream().filter(c->q.key().equals(c.groupKey())&&f.key().equals(c.fieldKey())).toList();
        boolean independent=strips&&!restricted&&d.variants().stream().allMatch(v->list(v.conditions()).isEmpty())
            &&list(p.inputLimits()).stream().noneMatch(l->q.key().equals(l.targetKey()));
        int missing=0,runs=0;
        BigDecimal first=null,last=null;
        List<String> ranges=new ArrayList<>();
        for(BigDecimal n=start;n.compareTo(upper)<=0;n=n.add(step)){
          if(Thread.currentThread().isInterrupted())throw new FillCoverage.Pending("검사가 중단되었습니다.");
          int length=n.intValue()+ref.offset();
          boolean gap=dp==null||length<1||dp[length]>ProductDiagramEngine.MAX_ITEMS;
          if(independent&&gap){
            missing++;
            if(first==null){first=n;runs++;}
            last=n;
          }else if(first!=null){
            if(ranges.size()<4)ranges.add(first.equals(last)?first+"":first+"~"+last);
            first=null;
          }
          if(gap&&(!independent||witnessed.add(signature(predicates,new Answer(List.of(),Map.of(f.key(),n))))))extra.add(new Condition(q.key(),f.key(),Operator.EQ,List.of(),null,n,null,false,false));

          if(extra.size()>MAX_SCENARIOS)throw new FillCoverage.Pending(label(q)+" / "+f.labels().customer()+"의 치수 조합이 많습니다.");
          if(n.stripTrailingZeros().scale()>0){extra.add(new Condition(q.key(),f.key(),Operator.EQ,List.of(),null,n,null,false,false));break;} // adjacent grid point is itself an invalid dimension
        }
        if(first!=null&&ranges.size()<4)ranges.add(first.equals(last)?first+"":first+"~"+last);
        if(missing>0)gaps.put(target," 원본 가로 범위에서 배치 불가능한 값 "+missing+"개 · "+String.join("mm, ",ranges)+"mm"+(runs>4?" 외 "+(runs-4)+"개 구간":"")+" (분기 적용 전).");
      }
    }
  }
  private void inspect(Question owner,String name,List<ArithmeticToken> expression) {
    if(!checked.add(Arrays.asList(owner.control(),expression)))return;
    Map<String,Axis> axes=new LinkedHashMap<>();
    for (var t:ProductStudioArithmetic.references(expression)) {
      Question q=byKey.get(t.groupKey());
      Field f=q.fields().stream().filter(x->x.key().equals(t.fieldKey())).findFirst().orElseThrow();
      BigDecimal step=f.step()==null?BigDecimal.ONE:f.step();
      BigDecimal lo=f.min()!=null?f.min():f.allowNegative()?MAX.negate().divideToIntegralValue(step).multiply(step):BigDecimal.ZERO;
      BigDecimal end=f.max()==null?MAX:f.max();
      if(end.compareTo(lo)<0)return; // original range validation owns empty domains
      BigDecimal hi=lo.add(end.subtract(lo).divideToIntegralValue(step).multiply(step));
      axes.put(t.groupKey()+":"+t.fieldKey(),new Axis(t.groupKey(),t.fieldKey(),step,lo,hi));
    }
    if(!axes.isEmpty())split(owner,name,expression,axes,0);
  }
  private void split(Question q,String name,List<ArithmeticToken> expr,Map<String,Axis> axes,int depth) {
    if(depth>256 || ++visits>MAX_SCENARIOS || Thread.currentThread().isInterrupted()){
      String reason=Thread.currentThread().isInterrupted()?"검사 중단":depth>256?"분할 깊이 초과":"구간 분할 한도 초과";
      StringBuilder detail=new StringBuilder(name).append(" · ").append(reason).append(" · 분석 구간 ").append(visits).append("개");
      for(Axis x:axes.values())for(Field field:byKey.get(x.group()).fields())if(field.key().equals(x.field()))
        detail.append(" / ").append(label(byKey.get(x.group()))).append(" ").append(field.labels().customer()).append(" ").append(x.lo()).append("~").append(x.hi());
      if(expr.stream().anyMatch(t->"DIV".equals(t.kind())))detail.append(" · 나누는 값에 0이 포함되는지도 확인하세요.");
      throw new Incomplete(q,detail.toString());
    }
    if((visits&127)==1)ValidationProgress.update("연동식 위험 구간 검사",visits,0,0);
    boolean outside=false;
    try {
      Range result=ProductStudioArithmetic.boxRange(expr,t->{
        Axis x=axes.get(t.groupKey()+":"+t.fieldKey());
        return new Range(x.lo(),x.hi());
      });
      BigDecimal min=q.control()==Control.NUMBER?MAX.negate():BigDecimal.ZERO;
      if(result.min().compareTo(min)>=0 && result.max().compareTo(MAX)<=0)return;
      outside=result.max().compareTo(min)<0 || result.min().compareTo(MAX)>0;
    } catch(IllegalArgumentException uncertain) {
      // Interval division across zero needs a smaller box. A singleton must still be replayed.
    }
    String key=null;long span=0;
    for(var e:axes.entrySet())if(e.getValue().steps()>span){key=e.getKey();span=e.getValue().steps();}
    if(outside || key==null){
      for(Axis x:axes.values()){
        if(x.lo().compareTo(x.hi())==0)cut(x,Operator.EQ,x.lo());
        else {cut(x,Operator.GE,x.lo());cut(x,Operator.LE,x.hi());}
      }
      if(extra.size()>MAX_SCENARIOS)throw new Incomplete(q,name);
      return;
    }
    Axis a=axes.get(key);
    BigDecimal mid=a.lo().add(a.step().multiply(BigDecimal.valueOf(span/2)));
    axes.put(key,new Axis(a.group(),a.field(),a.step(),a.lo(),mid));
    split(q,name,expr,axes,depth+1);
    axes.put(key,new Axis(a.group(),a.field(),a.step(),mid.add(a.step()),a.hi()));
    split(q,name,expr,axes,depth+1);
    axes.put(key,a);
  }
  private void cut(Axis a,Operator op,BigDecimal value) {
    extra.add(new Condition(a.group(),a.field(),op,List.of(),null,value,null,false,false));
  }
}
