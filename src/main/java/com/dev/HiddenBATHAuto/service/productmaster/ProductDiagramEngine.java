package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import static com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.Variant;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/** Pure geometry/validation shared by every actual answer path. No XML is evaluated. */
public final class ProductDiagramEngine {
  public static final int MAX_SIZE = 1_000_000, MAX_ITEMS = 500, MAX_VARIANTS = 100, MAX_MARKS = 100;
  private ProductDiagramEngine() {}
  private static void require(boolean ok, String message) { if (!ok) throw new IllegalArgumentException(message); }
  private static <T> List<T> list(List<T> v) { return v == null ? List.of() : v; }
  private static void key(String k) { require(k != null && k.matches("[A-Za-z0-9_-]{1,80}"), "도형 식별값이 올바르지 않습니다."); }

  public static List<Issue> structure(Process p) {
    List<Issue> issues = new ArrayList<>();
    if (p.diagrams().size() > 100) return List.of(new Issue("ERROR", "DIAGRAM", "도면 응답", "도면 질문은 최대 100개입니다."));
    for (var e : p.diagrams().entrySet()) {
      try { config(p, e.getKey(), e.getValue()); }
      catch (IllegalArgumentException ex) { issues.add(new Issue("ERROR", "DIAGRAM", p.questions().stream().filter(q -> q.key().equals(e.getKey()))
          .map(ProductStudioEngine::label).findFirst().orElse("도면 응답"), ex.getMessage(), e.getKey())); }
    }
    return issues;
  }
  public static void config(Process p, String owner, Config c) {
    Question q = p.questions().stream().filter(x -> owner.equals(x.key())).findFirst().orElse(null);
    require(q != null && q.control() == Control.NUMBER && !q.fixed(), "도면은 고객 숫자입력 질문에 연결해 주세요.");
    require(c != null, "도면 설정이 없습니다."); key(c.revision());
    require(("POSITION".equals(c.mode()) || "FILL".equals(c.mode())), "도면 완료 방식을 선택해 주세요.");
    if(c.answerFormat()!=null){var f=c.answerFormat();require(("LTR".equals(f.direction()) || "RTL".equals(f.direction())),"제품답변 읽기 방향을 선택해 주세요.");require(f.separator()!=null && f.separator().length()<=80,"제품답변 구분자는 80자까지입니다.");require(f.sizeTemplate()!=null && f.sizeTemplate().length()<=120 && (f.sizeTemplate().isEmpty() || f.sizeTemplate().contains("사이즈")),"사이즈 표시 형식에 ‘사이즈’를 넣거나, 사이즈를 표시하지 않으려면 비워 주세요.");}
    reference(p, owner, c.width()); reference(p, owner, c.height());
    require(!list(c.variants()).isEmpty() && list(c.variants()).size() <= MAX_VARIANTS, "도형 종류는 1~100개 등록해 주세요.");
    Set<String> ids = new HashSet<>(), fields = q.fields().stream().map(Field::key).collect(Collectors.toSet());
    if(c.fieldLabels()!=null)require(c.fieldLabels().size()<=20 && c.fieldLabels().entrySet().stream().allMatch(e -> fields.contains(e.getKey()) && e.getValue()!=null && e.getValue().length()<=120),"도면 개수 항목의 표시명을 확인해 주세요.");
    Set<String> connected = new HashSet<>();
    for (Variant v : c.variants()) {
      require(v != null, "빈 도형 종류는 저장할 수 없습니다."); key(v.key());
      require(ids.add(v.key()), "도형 식별값이 중복됩니다.");
      require(fields.contains(v.fieldKey()), "도형이 연결된 개수 항목이 없습니다."); connected.add(v.fieldKey());
      require(v.name() != null && !v.name().isBlank() && v.name().length() <= 120, "도형 이름은 1~120자로 입력해 주세요.");
      require(("RECT".equals(v.shape()) || "ELLIPSE".equals(v.shape())), "사각형 또는 원형·타원형을 선택해 주세요.");
      require(!"FILL".equals(c.mode()) || "RECT".equals(v.shape()), "꽉 채우기에서는 사각형만 사용할 수 있습니다.");
      require(v.sizeStep() >= 1 && v.sizeStep() <= MAX_SIZE, "도형 크기 조정 단위는 1~1,000,000mm의 정수로 입력해 주세요.");
      require(v.workName()==null || v.workName().length()<=120,"실무 명칭은 120자까지입니다.");
      dimension(p, owner, v.width(), v.sizeStep()); dimension(p, owner, v.height(), v.sizeStep());
      require(list(v.conditions()).size() <= 20, "도형 표시 조건은 최대 20개입니다.");
      for (Condition condition : list(v.conditions())) {
        require(condition != null, "도형 표시 조건을 확인해 주세요.");
        Question source = before(p, owner, condition.groupKey());
        if (source.control() == Control.NUMBER) {
          require(source.fields().stream().anyMatch(f -> f.key().equals(condition.fieldKey())), "도형 조건의 숫자 필드가 없습니다.");
          require(condition.operator()!=null && Set.of(Operator.EQ,Operator.NE,Operator.GT,Operator.GE,Operator.LT,Operator.LE,Operator.RANGE,Operator.PRESENT,Operator.ABSENT).contains(condition.operator()), "도형의 숫자 조건을 확인해 주세요.");
          if (!Set.of(Operator.PRESENT,Operator.ABSENT).contains(condition.operator())) {
            require(condition.lower() != null, "도형 조건의 기준값을 입력해 주세요.");
            if (condition.operator()==Operator.RANGE) require(condition.upper()!=null && (condition.upper().compareTo(condition.lower())>0 || condition.upper().compareTo(condition.lower())==0 && condition.lowerInclusive() && condition.upperInclusive()), "도형 조건 범위를 확인해 주세요.");
          }
        } else {
          require(source.control()==Control.RADIO || source.control()==Control.CHECKBOX, "도형 표시 조건은 앞의 선택형·숫자입력 질문을 사용합니다.");
          require(condition.operator()!=null && Set.of(Operator.EQ,Operator.NE,Operator.PRESENT,Operator.ABSENT).contains(condition.operator()), "도형의 선택 조건을 확인해 주세요.");
          if (condition.operator()==Operator.EQ || condition.operator()==Operator.NE) require(!list(condition.choiceKeys()).isEmpty()
              && list(condition.choiceKeys()).stream().allMatch(k -> source.choices().stream().anyMatch(x -> x.key().equals(k))), "도형 조건의 선택지가 없습니다.");
        }
      }
      require(list(v.marks()).size() <= MAX_MARKS, "내부 기호는 도형당 최대 100개입니다.");
      for (Mark m : list(v.marks())) {
        require(m!=null, "["+v.name()+"] 내부 기호가 비어 있습니다.");
        require(m.kind()!=null && Set.of("LINE","RECT","ELLIPSE","TRIANGLE_LEFT","TRIANGLE_RIGHT","TEXT").contains(m.kind())
            && m.x1()>=0 && m.x1()<=1000 && m.x2()>=0 && m.x2()<=1000 && m.y1()>=0 && m.y1()<=1000 && m.y2()>=0 && m.y2()<=1000,
            "["+v.name()+"] 내부 기호는 도형 안에 그려 주세요.");
        require(m.text()==null || m.text().length()<=80,"["+v.name()+"] 내부 문자는 80자까지 입력할 수 있습니다.");
        require(m.fontSize()==null || m.fontSize()>=1 && m.fontSize()<=300,
            "["+v.name()+"] 문자 크기는 1~300으로 입력해 주세요. 현재 크기: "+m.fontSize());
      }
    }
    require(connected.containsAll(fields), "모든 개수 항목에 도형을 한 개 이상 등록해 주세요.");
    for (Field f : q.fields()) require(!f.allowNegative() && !f.useDefault() && (f.step()==null || f.step().compareTo(BigDecimal.ONE)==0)
        && (f.min()==null || f.min().signum()>=0 && f.min().stripTrailingZeros().scale()<=0)
        && (f.max()==null || f.max().stripTrailingZeros().scale()<=0), "도면 수량은 배치한 도형을 1개씩 셉니다. 수량 간격은 1개로 고정하고 음수·소수·자동 기본값은 사용하지 마세요. 문 크기의 단위·최소·최대는 도형 등록·수정의 ‘가로·높이’에서 설정합니다.");
  }
  private static Question before(Process p, String owner, String source) {
    for (Question q : p.questions()) { if (q.key().equals(owner)) break; if (q.key().equals(source)) return q; }
    throw new IllegalArgumentException("도면은 현재 질문보다 앞의 질문을 참조해야 합니다. 순서와 참조를 확인해 주세요.");
  }
  private static void reference(Process p, String owner, Ref r) {
    require(r!=null, "도면 가로·높이의 앞 질문 필드를 선택해 주세요.");
    require(r.offset()!=null && Math.abs((long)r.offset())<=MAX_SIZE,"도면 가감값은 −1,000,000~1,000,000mm 정수로 입력해 주세요.");
    require(r.leading()==null || r.leading().signum()>=0 && r.leading().compareTo(BigDecimal.valueOf(Math.abs((long)r.offset())))<=0,
        "도면 좌측·상단 배분값은 0~"+Math.abs((long)r.offset())+"mm여야 합니다. 반대쪽과의 합은 가감 총량과 같아야 합니다.");
    Question q=before(p,owner,r.questionKey());
    require(q.control()==Control.NUMBER && q.fields().stream().anyMatch(f -> f.key().equals(r.fieldKey())), "참조할 숫자입력 필드를 찾을 수 없습니다.");
  }
  private static void dimension(Process p,String owner,Dimension d,int step) {
    require(d!=null && d.mode()!=null, "도형 가로·높이의 치수 방식을 선택해 주세요.");
    switch(d.mode()) {
      case "FIXED" -> size(d.value());
      case "REFERENCE" -> reference(p,owner,d.source());
      case "RANGE" -> { require(d.min()!=null && d.max()!=null,"치수 범위의 최소·최대값을 입력해 주세요.");
        require(d.min()>=0 && d.max()<=MAX_SIZE && min(d)<=max(d) && min(d)>0,"치수 범위가 비어 있거나 허용 크기를 벗어났습니다.");
        require(min(d,step)<=max(d,step),"도형 치수 범위 안에 크기 조정 단위의 배수가 없습니다. 최소·최대 또는 조정 단위를 확인해 주세요."); }
      default -> throw new IllegalArgumentException("도형 치수 방식이 올바르지 않습니다.");
    }
  }
  private static void size(Integer n) { require(n!=null && n>0 && n<=MAX_SIZE,"치수는 1~1,000,000mm의 정수로 입력해 주세요."); }
  public static int min(Dimension d) { return d.min() + (d.minInclusive()?0:1); }
  public static int max(Dimension d) { return d.max() - (d.maxInclusive()?0:1); }
  public static int min(Dimension d,int step) { return ((min(d)+step-1)/step)*step; }
  public static int max(Dimension d,int step) { return (max(d)/step)*step; }
  static int value(Ref r,Map<String,Answer> answers) {
    Answer a=answers.get(r.questionKey()); Object n=a==null || a.fields()==null?null:a.fields().get(r.fieldKey());
    require(n!=null,"도면 크기에 필요한 앞 질문의 숫자 답변이 없습니다. 분기와 입력값을 확인해 주세요.");
    try { int i=new BigDecimal(n.toString()).intValueExact();size(i);long adjusted=(long)i+r.offset();require(adjusted>0 && adjusted<=MAX_SIZE,"도면 가감 후 치수는 1~1,000,000mm여야 합니다. 기준 "+i+"mm / 가감 "+r.offset()+"mm");return (int)adjusted; }
    catch (ArithmeticException | NumberFormatException ex) { throw new IllegalArgumentException("도면 치수로 사용하는 앞 답변은 소수 없이 양의 정수 mm로 입력해 주세요."); }
  }
  public static boolean available(Variant v,Map<String,Answer> answers) {
    return list(v.conditions()).stream().allMatch(c -> answers.containsKey(c.groupKey()) && ProductStudioEngine.matches(c, answers.get(c.groupKey())));
  }
  private static boolean fits(Dimension d,int n,Map<String,Answer> answers,int step) {
    if(n<=0 || n>MAX_SIZE) return false;
    return switch(d.mode()) { case "FIXED" -> n==d.value(); case "REFERENCE" -> n==value(d.source(),answers); case "RANGE" -> n>=min(d,step)&&n<=max(d,step)&&n%step==0; default -> false; };
  }
  // Counterexample search only. These candidate strips cannot prove coverage.
  // The normal diagram validator must verify every candidate before reporting it.
  static Answer stripCandidate(Config c, Variant v, Map<String,Answer> answers) {
    try {
      int w=value(c.width(),answers), h=value(c.height(),answers), step=v.sizeStep();
      if (!"RECT".equals(v.shape()) || !fits(v.height(),h,answers,step)) return null;
      int unit="RANGE".equals(v.width().mode()) ? step : 1;
      if (w%unit!=0) return null;
      for (int n=1; n<=Math.min(MAX_ITEMS,w/unit); n++) {
        int a=(w/unit/n)*unit, extra=(w/unit)%n;
        if (!fits(v.width(),a,answers,step) || extra>0 && !fits(v.width(),a+unit,answers,step)) continue;
        List<Placement> tiles=new ArrayList<>();
        int x=0;
        for (int i=0;i<n;i++) {
          int width=a+(i<extra?unit:0);
          tiles.add(new Placement("validation_"+i,v.key(),x,0,width,h));
          x+=width;
        }
        return new Answer(List.of(),Map.of(),new Layout(1,c.revision(),w,h,tiles,null));
      }
    } catch (IllegalArgumentException unavailable) { return null; }
    return null;
  }

  public static List<Field> countFields(Config c,List<Field> fields,Map<String,Answer> preceding,Set<String> hiddenFields) {
    int w,h;try{w=value(c.width(),preceding);h=value(c.height(),preceding);}catch(IllegalArgumentException ex){return fields;}
    List<Field> result=new ArrayList<>();
    for(Field f:fields){int upper=0;
      for(Variant v:c.variants())if(v.fieldKey().equals(f.key()) && available(v,preceding)
          && list(v.conditions()).stream().noneMatch(k -> hiddenFields.contains(k.groupKey()+":"+k.fieldKey())))try{
        int a="RANGE".equals(v.width().mode())?min(v.width(),v.sizeStep()):"FIXED".equals(v.width().mode())?v.width().value():value(v.width().source(),preceding);
        int b="RANGE".equals(v.height().mode())?min(v.height(),v.sizeStep()):"FIXED".equals(v.height().mode())?v.height().value():value(v.height().source(),preceding);
        if(a<=w&&b<=h){double area=(double)a*b*("ELLIPSE".equals(v.shape())?Math.PI/4:1);upper=Math.max(upper,(int)Math.min(MAX_ITEMS,Math.floor((double)w*h/area+1e-9)));}
      }catch(IllegalArgumentException ignored){/* path() reports the missing source. */}
      BigDecimal max=BigDecimal.valueOf(upper);if(f.max()!=null)max=max.min(f.max());
      result.add(ProductStudioConstraints.bound(f,f.min()==null?BigDecimal.ZERO:f.min(),max));
    }
    return result;
  }
  public static List<Ref> references(Config c) {
    require(c!=null,"도면 설정이 없습니다.");List<Ref> refs=new ArrayList<>();if(c.width()!=null)refs.add(c.width());if(c.height()!=null)refs.add(c.height());
    for(Variant v:list(c.variants())){require(v!=null,"빈 도형 종류는 사용할 수 없습니다.");for(Dimension d:new Dimension[]{v.width(),v.height()}){require(d!=null,"["+v.name()+"] 가로·높이 치수 설정이 없습니다.");if("REFERENCE".equals(d.mode())&&d.source()!=null)refs.add(d.source());}}
    return refs;
  }
  public static List<String> path(Config c,List<Field> shown,Map<String,Answer> preceding,Set<String> hiddenFields) {
    try {return path(c,shown,preceding,hiddenFields,new ArrayList<>());}
    catch(FillCoverage.Pending ex){return List.of(ex.getMessage());}
  }
  static List<String> path(Config c,List<Field> shown,Map<String,Answer> preceding,Set<String> hiddenFields,
      List<String> oversizedAxes) {
    return path(c,shown,preceding,hiddenFields,oversizedAxes,List.of());
  }
  static List<String> path(Config c,List<Field> shown,Map<String,Answer> preceding,Set<String> hiddenFields,
      List<String> oversizedAxes,List<ProductStudioConstraints.Bound> sums) {
    try {
      int w=value(c.width(),preceding),h=value(c.height(),preceding);
      Set<String> allowed=shown.stream().map(Field::key).collect(Collectors.toSet());
      List<Variant> active=c.variants().stream().filter(v -> allowed.contains(v.fieldKey()) && available(v,preceding)
          && list(v.conditions()).stream().noneMatch(k -> hiddenFields.contains(k.groupKey()+":"+k.fieldKey()))).toList();
      if(active.isEmpty())return List.of("현재 경로에서 생성할 도형이 없습니다. 도형 표시 조건과 입력묶음 분기를 확인해 주세요.");
      boolean possible=false;List<String> oversized=new ArrayList<>();
      // A horizontal/vertical line through an exact rectangular tiling must be
      // covered by a sum of legal edge lengths. Only reject a proven impossibility.
      boolean fill=oversizedAxes!=null && "FILL".equals(c.mode());
      // Constructive certificate: every row is one full-height rectangle.
      // Only skip the solver if the exact count satisfies all displayed bounds.
      boolean strip=fill&&sums.isEmpty();
      if(strip)for(Field f:shown)if(f.min()!=null&&f.min().signum()>0){strip=false;break;}
      if(strip)for(Variant v:active){
        if(!"REFERENCE".equals(v.height().mode())||!c.height().equals(v.height().source())
            ||"REFERENCE".equals(v.width().mode())){strip=false;break;}
      }
      if(strip)for(Variant v:active){
        int unit="FIXED".equals(v.width().mode())?v.width().value():v.sizeStep();
        int lo="FIXED".equals(v.width().mode())?unit:min(v.width(),unit);
        int hi="FIXED".equals(v.width().mode())?unit:max(v.width(),unit);
        int count=(w+hi-1)/hi;
        if(w%unit==0&&count<=MAX_ITEMS&&count<=w/lo){
          for(Field f:shown)if(f.key().equals(v.fieldKey())&&
              (f.max()==null||f.max().compareTo(BigDecimal.valueOf(count))>=0))return List.of();
        }
      }
      List<Edge> widths=fill?new ArrayList<>():null, heights=fill?new ArrayList<>():null;
      List<FillCoverage.Tile> tiles=fill?new ArrayList<>():null;
      for(Variant v:active) {
        int vw="RANGE".equals(v.width().mode())?min(v.width(),v.sizeStep()):"FIXED".equals(v.width().mode())?v.width().value():value(v.width().source(),preceding);
        int vh="RANGE".equals(v.height().mode())?min(v.height(),v.sizeStep()):"FIXED".equals(v.height().mode())?v.height().value():value(v.height().source(),preceding);
        if(vw<=w && vh<=h) {
          possible=true;
          if(fill) {
            tiles.add(new FillCoverage.Tile(FillCoverage.side(v.width(),v.sizeStep(),vw),FillCoverage.side(v.height(),v.sizeStep(),vh),v.fieldKey()));
            widths.add(edge(v.width(),vw,v.sizeStep()));
            heights.add(edge(v.height(),vh,v.sizeStep()));
          }
        }
        else {
          if (oversizedAxes != null) oversizedAxes.add(v.key()+":"+(vw>w?"W":"")+(vh>h?"H":""));
          oversized.add("["+v.name()+"] 최소 허용 "+vw+" × "+vh+"mm");
        }
      }
      if(!possible)return List.of("배치 영역 "+w+" × "+h+"mm에 들어가는 도형이 없습니다. "+String.join(" / ",oversized)+". 도형의 가로·높이 제한 또는 앞 질문의 치수와 가감값을 확인해 주세요.");
      if(fill) {
        List<String> failures=new ArrayList<>();
        checkSpan("가로",w,widths,failures);
        checkSpan("높이",h,heights,failures);
        if(failures.isEmpty()){
          String failure=FillCoverage.check(w,h,tiles);
          if(failure==null)failure=FillCoverage.quantities(w,h,tiles,shown,sums);
          if(failure!=null)failures.add(failure);
        }
        return failures;
      }
      return List.of();
    } catch(IllegalArgumentException ex){return List.of(ex.getMessage());}
  }
  private record Edge(int min,int max,int step) {}
  private static Edge edge(Dimension dimension,int lo,int step) {
    return "RANGE".equals(dimension.mode())?new Edge(lo,max(dimension,step),step):new Edge(lo,lo,lo);
  }
  private static int gcd(int a,int b){while(b!=0){int r=a%b;a=b;b=r;}return a;}
  private static void checkSpan(String axis,int span,List<Edge> edges,List<String> errors){
    int divisor=0,largest=0;
    for(Edge e:edges){
      int first=(span+e.max()-1)/e.max();
      if(span%e.step()==0 && first<=MAX_ITEMS && first<=span/e.min())return;
      divisor=gcd(divisor,e.step());
      largest=Math.max(largest,e.max());
    }
    boolean impossible=span%divisor!=0 || (long)largest*MAX_ITEMS<span;
    // Sliding window per residue class. Minimum number of tiles to attain each length.
    if(!impossible && (long)edges.size()*span/divisor<=200_000){
      int end=span/divisor;
      int[] cost=new int[end+1];
      Arrays.fill(cost,MAX_ITEMS+1);cost[0]=0;
      int[] queue=new int[end+1];
      for(Edge e:edges) {
        int step=e.step()/divisor,lo=e.min()/divisor,hi=e.max()/divisor;
        for(int residue=0;residue<step && residue+lo<=end;residue++){
          int head=0,tail=0;
          for(int x=residue+lo;x<=end;x+=step){
            int start=x-lo;
            while(head<tail && queue[head]<x-hi)head++;
            while(head<tail && cost[queue[tail-1]]>=cost[start])tail--;
            queue[tail++]=start;
            cost[x]=Math.min(cost[x],1+cost[queue[head]]);
          }
        }
        if(cost[end]<=MAX_ITEMS)return;
      }
      impossible=true;
    }
    if(impossible)errors.add("꽉 채우기 · "+axis+" "+span+"mm를 현재 도형의 허용 치수 합으로 만들 수 없습니다. "
        +"공통 단위 "+divisor+"mm, 한 도형 최대 "+largest+"mm, 배치 최대 "+MAX_ITEMS+"개입니다. "
        +"원본 "+axis+"의 간격·가감값 또는 도형별 최소·최대와 조정 단위를 확인하세요.");
  }

  /** Actual layout is authoritative. Submitted counts and submitted definition snapshots are ignored. */
  public static Answer answer(Process p,Question q,List<Field> shown,Map<String,Answer> preceding,Answer raw,Set<String> hiddenFields) {
    Config c=p.diagrams().get(q.key());
    Layout l=raw.diagram(); require(l!=null,"확정된 도면 배치 정보가 전달되지 않았습니다. 그림이 임시로 표시되더라도 배치 데이터가 없는 답변은 가격계산에 사용할 수 없습니다. 배치 수정에서 적용 후에도 반복되면 상세 검사 정보를 관리자에게 전달해 주세요.");
    require(l.schemaVersion()==1 && c.revision().equals(l.revision()),"도면 설정이 변경되었습니다. 배치를 다시 확인해 주세요.");
    int w=value(c.width(),preceding), h=value(c.height(),preceding);
    require(l.width()==w && l.height()==h,"앞 질문의 도면 크기가 변경되었습니다. 현재 필요한 크기 "+w+" × "+h+"mm / 배치 당시 "+l.width()+" × "+l.height()+"mm입니다. 새 크기에 맞춰 도형을 조정해 주세요.");
    require(l.items()!=null && l.items().size()<=MAX_ITEMS,"배치 도형은 최대 500개입니다.");
    Set<String> allowed=shown.stream().map(Field::key).collect(Collectors.toSet()), ids=new HashSet<>();
    Map<String,Object> counts=new LinkedHashMap<>();shown.forEach(f -> counts.put(f.key(),BigDecimal.ZERO));
    Map<String,Variant> variants=c.variants().stream().collect(Collectors.toMap(Variant::key,x -> x));
    long area=0;
    for(int i=0;i<l.items().size();i++) {
      Placement x=l.items().get(i); require(x!=null,"빈 배치 도형이 포함되어 있습니다.");key(x.id());
      require(ids.add(x.id()),"배치 도형 식별값이 중복됩니다."); Variant v=variants.get(x.variantKey());
      require(v!=null && allowed.contains(v.fieldKey()) && available(v,preceding) && list(v.conditions()).stream().noneMatch(k -> hiddenFields.contains(k.groupKey()+":"+k.fieldKey())),"현재 분기에서 사용할 수 없는 도형이 배치되어 있습니다.");
      String fieldName=q.fields().stream().filter(f -> f.key().equals(v.fieldKey())).map(f -> f.labels().customer()).findFirst().orElse("");
      String shapeName=fieldName.isBlank() || v.name().startsWith(fieldName)?v.name():fieldName+" - "+v.name();
      checkDimension((i+1)+"번 ["+shapeName+"] · 가로",v.width(),x.width(),preceding,v.sizeStep());
      checkDimension((i+1)+"번 ["+shapeName+"] · 높이",v.height(),x.height(),preceding,v.sizeStep());
      require(Math.abs((long)x.x())<=MAX_SIZE && Math.abs((long)x.y())<=MAX_SIZE,v.name()+": 위치 좌표는 ±1,000,000mm 안에 입력해 주세요.");
      require(x.x()>=0 && x.y()>=0 && (long)x.x()+x.width()<=w && (long)x.y()+x.height()<=h,
          (i+1)+"번 "+v.name()+": 도면 밖으로 나갑니다. 초과 치수: 왼쪽 "+Math.max(0L,-(long)x.x())+" / 오른쪽 "+Math.max(0L,(long)x.x()+x.width()-w)+" / 위 "+Math.max(0L,-(long)x.y())+" / 아래 "+Math.max(0L,(long)x.y()+x.height()-h)+"mm. 위치·크기를 도면 안으로 조정해 주세요.");
      for(int j=0;j<i;j++) {var other=l.items().get(j);var ov=variants.get(other.variantKey());
        if(overlaps(x,v.shape(),other,ov.shape())) throw new IllegalArgumentException((i+1)+"번 "+v.name()+"과 "+(j+1)+"번 "+ov.name()+"이 겹칩니다. "+("RECT".equals(v.shape())&&"RECT".equals(ov.shape())?"겹친 영역":"겹침 확인 범위")+" "+(Math.min((long)x.x()+x.width(),(long)other.x()+other.width())-Math.max(x.x(),other.x()))+" × "+(Math.min((long)x.y()+x.height(),(long)other.y()+other.height())-Math.max(x.y(),other.y()))+"mm. 두 도형의 변이 맞닿도록 위치·크기를 조정해 주세요.");
      }
      area+=(long)x.width()*x.height(); counts.put(v.fieldKey(),((BigDecimal)counts.get(v.fieldKey())).add(BigDecimal.ONE));
    }
    if("FILL".equals(c.mode()) && area!=(long)w*h) {
      List<Gap> gaps=emptyRegions(w,h,l.items());
      String positions=gaps.stream().limit(3).map(g -> g.width()+" × "+g.height()+"mm (왼쪽 "+g.x()+"mm · 위 "+g.y()+"mm부터)").collect(Collectors.joining(" / "));
      throw new IllegalArgumentException("빈 공간 "+gaps.size()+"곳 · 합계 "+String.format(java.util.Locale.KOREA,"%,d",(long)w*h-area)+"mm²가 남아 있습니다. "+positions+". 도면의 주황색 표시를 확인하고 도형을 이동하거나 허용 치수 안에서 늘려 주세요.");
    }
    List<Placement> items=l.items().stream().sorted(Comparator.comparing(Placement::id)).toList();
    return new Answer(List.of(),counts,new Layout(1,c.revision(),w,h,items,c));
  }
  /** Saved shape identities provide display detail; the original aggregate fields still drive pricing. */
  public static String countText(Layout layout, String fieldKey) {
    if (layout == null || layout.snapshot() == null || layout.items() == null || layout.snapshot().variants() == null) return null;
    Map<String,Variant> variants = new LinkedHashMap<>();
    for (Variant v : layout.snapshot().variants()) variants.put(v.key(),v);
    Map<String,Integer> counts = new LinkedHashMap<>();
    for (Placement item : layout.items()) {
      Variant v = item == null ? null : variants.get(item.variantKey());
      if (v == null) return null;
      if (Objects.equals(v.fieldKey(),fieldKey)) counts.merge(v.key(),1,Integer::sum);
    }
    List<String> parts = new ArrayList<>();
    for (Variant v : layout.snapshot().variants()) if (counts.containsKey(v.key())) {
      String widths=layout.items().stream().filter(x -> v.key().equals(x.variantKey()))
          .map(x -> x.width()+"mm").collect(Collectors.joining(" / "));
      parts.add(v.name()+" "+counts.get(v.key())+"개 · 가로 "+widths);
    }
    int total = counts.values().stream().mapToInt(Integer::intValue).sum();
    return parts.isEmpty() ? "0개" : String.join(", ",parts)+(parts.size()>1?" (합계 "+total+"개)":"");
  }
  public static String workText(Layout layout) {
    if(layout==null || layout.snapshot()==null || layout.items()==null)return "";
    Config c=layout.snapshot();AnswerFormat f=c.answerFormat();String direction=f==null?"LTR":f.direction(),separator=f==null?"":f.separator(),template=f==null?"(사이즈)":f.sizeTemplate();
    Map<String,Variant> variants=list(c.variants()).stream().collect(Collectors.toMap(Variant::key,v->v));
    Comparator<Placement> order=Comparator.comparingInt(Placement::x);if("RTL".equals(direction))order=order.reversed();order=order.thenComparingInt(Placement::y).thenComparing(Placement::id);
    return list(layout.items()).stream().sorted(order).map(item->{Variant v=variants.get(item.variantKey());require(v!=null,"제품답변에 사용한 도형 종류가 없습니다.");String name=v.workName()==null || v.workName().isBlank()?v.name():v.workName().strip();return name+template.replace("사이즈",Integer.toString(item.width()));}).collect(Collectors.joining(separator));
  }
  private static void checkDimension(String name,Dimension d,int n,Map<String,Answer> answers,int step) {
    if(fits(d,n,answers,step)) return;
    if ("RANGE".equals(d.mode())) {
      if (n < min(d,step)) throw new IllegalArgumentException(name+": 최소 "+min(d,step)+"mm 미만으로 제작할 수 없습니다. 현재 "+n+"mm / 최대 "+max(d,step)+"mm · "+step+"mm 단위입니다.");
      if (n > max(d,step)) throw new IllegalArgumentException(name+": 최대 "+max(d,step)+"mm를 초과하여 제작할 수 없습니다. 현재 "+n+"mm / 최소 "+min(d,step)+"mm · "+step+"mm 단위입니다.");
    }
    String expected=switch(d.mode()) {
      case "RANGE" -> "허용 "+min(d,step)+"~"+max(d,step)+"mm · 크기 조정 단위 "+step+"mm 배수";
      case "REFERENCE" -> "앞 답변 연결값 "+value(d.source(),answers)+"mm와 동일";
      case "FIXED" -> "고정값 "+d.value()+"mm와 동일";
      default -> "올바른 치수 방식";
    };
    throw new IllegalArgumentException(name+": 현재 "+n+"mm는 허용되지 않습니다. "+expected+"로 맞춰 주세요.");
  }
  private record Gap(int x,int y,int width,int height) {}
  private static List<Gap> emptyRegions(int width,int height,List<Placement> items) {
    List<Gap> regions=new ArrayList<>();regions.add(new Gap(0,0,width,height));
    for(Placement p:items){List<Gap> next=new ArrayList<>();for(Gap r:regions){
      int x=Math.max(r.x(),p.x()),y=Math.max(r.y(),p.y()),right=Math.min(r.x()+r.width(),p.x()+p.width()),bottom=Math.min(r.y()+r.height(),p.y()+p.height());
      if(x>=right||y>=bottom){next.add(r);continue;}
      if(y>r.y())next.add(new Gap(r.x(),r.y(),r.width(),y-r.y()));
      if(bottom<r.y()+r.height())next.add(new Gap(r.x(),bottom,r.width(),r.y()+r.height()-bottom));
      if(x>r.x())next.add(new Gap(r.x(),y,x-r.x(),bottom-y));
      if(right<r.x()+r.width())next.add(new Gap(right,y,r.x()+r.width()-right,bottom-y));
    }regions=next;}return regions;
  }
  public static Config mapConfig(Config c,String revision,java.util.function.Function<String,String> question,
      java.util.function.BiFunction<String,String,String> field,java.util.function.Function<Condition,Condition> condition,String owner) {
    java.util.function.Function<Ref,Ref> ref = r -> r==null?null:new Ref(question.apply(r.questionKey()),field.apply(r.questionKey(),r.fieldKey()),r.offset(),r.leading());
    java.util.function.Function<Dimension,Dimension> dimension = d -> new Dimension(d.mode(),d.value(),d.min(),d.max(),d.minInclusive(),d.maxInclusive(),ref.apply(d.source()));
    List<Variant> variants=new ArrayList<>();for(int i=0;i<c.variants().size();i++){var v=c.variants().get(i);variants.add(new Variant("V"+i,field.apply(owner,v.fieldKey()),v.name(),v.shape(),dimension.apply(v.width()),dimension.apply(v.height()),v.marks(),list(v.conditions()).stream().map(condition).toList(),v.sizeStep(),v.workName()));}
    Map<String,String> labels=new LinkedHashMap<>();if(c.fieldLabels()!=null)c.fieldLabels().forEach((k,v)->labels.put(field.apply(owner,k),v));
    return new Config(revision,c.mode(),ref.apply(c.width()),ref.apply(c.height()),variants,labels,c.answerFormat());
  }
  public static Layout remapLayout(Layout layout,Config before,Config after) {
    require(before!=null && after!=null && before.variants().size()==after.variants().size(),"복사할 도면 설정이 일치하지 않습니다. 도면을 다시 시험해 주세요.");
    Map<String,String> variants=new HashMap<>();for(int i=0;i<before.variants().size();i++)variants.put(before.variants().get(i).key(),after.variants().get(i).key());
    List<Placement> items=new ArrayList<>();for(var x:layout.items()){String key=variants.get(x.variantKey());require(key!=null,"복사할 도형 종류가 없습니다.");items.add(new Placement(x.id(),key,x.x(),x.y(),x.width(),x.height()));}
    return new Layout(1,after.revision(),layout.width(),layout.height(),items,after);
  }
  public static Layout canonical(Layout layout) {
    if(layout==null)return null;
    var sorted=list(layout.items()).stream().sorted(Comparator.comparing(Placement::variantKey)
        .thenComparingInt(Placement::x).thenComparingInt(Placement::y).thenComparingInt(Placement::width).thenComparingInt(Placement::height)).toList();
    List<Placement> items=new ArrayList<>();for(int i=0;i<sorted.size();i++){var x=sorted.get(i);items.add(new Placement("P"+i,x.variantKey(),x.x(),x.y(),x.width(),x.height()));}
    return new Layout(layout.schemaVersion(),layout.revision(),layout.width(),layout.height(),items,layout.snapshot());
  }
  /** Axis aligned ellipse intersection by convex quadratic projection. Touching is permitted. */
  public static boolean overlaps(Placement a,String as,Placement b,String bs) {
    if ((long)a.x()+a.width()<=b.x() || (long)b.x()+b.width()<=a.x() || (long)a.y()+a.height()<=b.y() || (long)b.y()+b.height()<=a.y()) return false;
    if("RECT".equals(as)&&"RECT".equals(bs))return true;
    if("RECT".equals(as))return ellipseRect(b,a);
    if("RECT".equals(bs))return ellipseRect(a,b);
    double ax=a.width()/2.0,ay=a.height()/2.0,bx=b.width()/2.0,by=b.height()/2.0;
    double dx=Math.abs(a.x()+ax-b.x()-bx),dy=Math.abs(a.y()+ay-b.y()-by);
    if(dx*dx/(ax*ax)+dy*dy/(ay*ay)<=1)return true;
    double lo=0,hi=1;
    while(projected(dx,dy,ax,ay,bx,by,hi)>1)hi*=2;
    for(int i=0;i<100;i++){double mid=(lo+hi)/2;if(projected(dx,dy,ax,ay,bx,by,mid)>1)lo=mid;else hi=mid;}
    double x=dx/(1+hi*bx*bx/(ax*ax)),y=dy/(1+hi*by*by/(ay*ay));
    return (x-dx)*(x-dx)/(bx*bx)+(y-dy)*(y-dy)/(by*by)<1-1e-12;
  }
  private static double projected(double dx,double dy,double ax,double ay,double bx,double by,double l){
    double x=dx/(1+l*bx*bx/(ax*ax)),y=dy/(1+l*by*by/(ay*ay));return x*x/(ax*ax)+y*y/(ay*ay);
  }
  private static boolean ellipseRect(Placement e,Placement r){
    double a=e.width()/2.0,b=e.height()/2.0,cx=e.x()+a,cy=e.y()+b;
    double dx=cx-Math.max(r.x(),Math.min(cx,(double)r.x()+r.width())),dy=cy-Math.max(r.y(),Math.min(cy,(double)r.y()+r.height()));
    return dx*dx/(a*a)+dy*dy/(b*b)<1-1e-12;
  }
}
