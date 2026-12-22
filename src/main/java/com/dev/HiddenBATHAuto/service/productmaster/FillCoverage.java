package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.dto.productmaster.ProductDiagramDtos.*;
import static com.dev.HiddenBATHAuto.service.productmaster.ProductDiagramEngine.*;
import java.util.*;

/** Unbounded reuse of rectangular variants, subject to the global placement count.
 * Unknown is never a successful validation. Final layout validation still checks
 * the submitted geometry, per-field quantities and sum constraints independently. */
final class FillCoverage {
  record Side(int min,int max,int step) {}
  record Tile(Side x,Side y,String field) {
    Tile(Side x,Side y){this(x,y,"");}
  }
  static Side side(Dimension d,int step,int resolved){
    return "RANGE".equals(d.mode()) ? new Side(min(d,step),max(d,step),step)
        : new Side(resolved,resolved,resolved);
  }
  static final class Pending extends RuntimeException {
    private static final long serialVersionUID=1L;
    Pending(String detail){super("도면 배치 검사 미완료 · "+detail+" 도형의 치수 범위와 조정 단위를 확인하고 다시 검사해 주세요.");}
  }
  // Minimum tile count for EVERY length. Monotone queue by residue makes
  // a range cost O(limit) irrespective of the number of legal edge values.
  static int[] counts(Collection<Side> sides,int limit){
    int[] dp=new int[limit+1],queue=new int[limit+1];
    Arrays.fill(dp,MAX_ITEMS+1);dp[0]=0;
    for(Side e:new LinkedHashSet<>(sides)){
      if(Thread.currentThread().isInterrupted())throw new Pending("검사가 중단되었습니다.");
      for(int r=0;r<e.step&&r+e.min<=limit;r++){
        int head=0,tail=0;
        for(int x=r+e.min;x<=limit;x+=e.step){
          int start=x-e.min;
          while(head<tail&&queue[head]<x-e.max)head++;
          while(head<tail&&dp[queue[tail-1]]>=dp[start])tail--;
          queue[tail++]=start;
          dp[x]=Math.min(dp[x],1+dp[queue[head]]);
        }
      }
    }
    return dp;
  }
  static boolean contains(Side e,int n){return n>=e.min&&n<=e.max&&n%e.step==0;}
  static boolean repeat(Side e,int n){
    return n%e.step==0&&(n+e.max-1)/e.max<=Math.min(MAX_ITEMS,n/e.min);
  }
  private static long gcd(long a,long b){while(b>0){long r=a%b;a=b;b=r;}return a;}
  static long unit(Side s){return s.min==s.max?s.min:s.step;}
  static String check(int w,int h,List<Tile> input){
    List<Tile> tiles=input.stream().distinct().toList();
    long g=0,largest=0;
    for(Tile t:tiles){
      if(contains(t.y,h)&&repeat(t.x,w)||contains(t.x,w)&&repeat(t.y,h))return null;
      g=gcd(g,unit(t.x)*unit(t.y));
      largest=Math.max(largest,(long)Math.min(w,t.x.max)*Math.min(h,t.y.max));
      int nx=(w+t.x.max-1)/t.x.max,ny=(h+t.y.max-1)/t.y.max;
      if((long)nx*ny<=MAX_ITEMS&&repeat(t.x,w)&&repeat(t.y,h))return null;
    }
    long area=(long)w*h;
    String label="도면 "+w+" × "+h+"mm · ";
    if(area%g!=0)return label+"전체 면적 "+area+"㎟가 허용 도형 면적 공통 단위 "+g+"㎟의 배수가 아닙니다. 도형 가로·높이 또는 도면 치수를 조정해 주세요.";
    if(area>largest*MAX_ITEMS)return label+"최대 "+MAX_ITEMS+"개로 면적을 채울 수 없습니다. 도형 최대 크기를 늘려 주세요.";
    if(tiles.stream().allMatch(t->t.y.min==h))
      return counts(tiles.stream().map(Tile::x).toList(),w)[w]<=MAX_ITEMS?null:label+"가로를 채울 수 없습니다. 도형 너비 범위를 확인해 주세요.";
    if(tiles.stream().allMatch(t->t.x.min==w))
      return counts(tiles.stream().map(Tile::y).toList(),h)[h]<=MAX_ITEMS?null:label+"높이를 채울 수 없습니다. 도형 높이 범위를 확인해 주세요.";
    TreeMap<Integer,Integer> initial=new TreeMap<>();initial.put(0,0);initial.put(w,h);
    return new FillCoverage().place(initial,tiles,h,0,label)?null:label+"겹침과 빈 공간 없이 배치할 수 없습니다. 도형별 가로·높이 조합과 조정 단위를 확인해 주세요.";
  }
  private final Map<String,Integer> usedByField=new HashMap<>();
  private final Map<String,Integer> maxima=new HashMap<>();
  private List<com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Field> fields=List.of();
  private List<ProductStudioConstraints.Bound> sums=List.of();
  static String quantities(int w,int h,List<Tile> input,
      List<com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Field> fields,
      List<ProductStudioConstraints.Bound> sums) {
    FillCoverage solver=new FillCoverage();
    List<String> restrictions=new ArrayList<>();
    for(var field:fields){
      int physical=0;
      for(var t:input)if(field.key().equals(t.field))
        physical=Math.max(physical,(int)Math.min(MAX_ITEMS,(long)w*h/((long)t.x.min*t.y.min)));
      if(field.min()!=null&&field.min().signum()>0||field.max()!=null&&field.max().compareTo(java.math.BigDecimal.valueOf(physical))<0)
        restrictions.add(field.labels().customer()+" "+(field.min()==null?0:field.min())+"~"+(field.max()==null?physical:field.max())+"개");
      solver.maxima.put(field.key(),field.max()==null?physical:field.max().min(java.math.BigDecimal.valueOf(physical)).intValue());
    }
    for(var sum:sums)restrictions.add("합계 ["+sum.limit().name()+"]");
    if(restrictions.isEmpty())return null;
    solver.fields=fields;solver.sums=sums;
    TreeMap<Integer,Integer> initial=new TreeMap<>();initial.put(0,0);initial.put(w,h);
    String label="도면 "+w+" × "+h+"mm · "+String.join(", ",restrictions);
    return solver.place(initial,input.stream().distinct().toList(),h,0,label)?null:
        label+" 조건으로 영역을 채울 수 없습니다. 도형별 개수 범위와 합계 제한을 함께 조정해 주세요.";
  }
  private boolean complete(){
    if(fields.isEmpty())return true;
    Map<String,Object> values=new HashMap<>();
    for(var field:fields){
      var n=java.math.BigDecimal.valueOf(usedByField.getOrDefault(field.key(),0));
      if(field.min()!=null&&field.min().compareTo(n)>0)return false;
      values.put(field.key(),n);
    }
    return ProductStudioConstraints.sumErrors(sums,new com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Answer(List.of(),values),true).isEmpty();
  }
  private int work;
  // At the leftmost lowest unfilled corner every exact tiling has a tile
  // anchored there. Explore all legal dimensions, retaining only the skyline.
  private boolean place(TreeMap<Integer,Integer> levels,List<Tile> tiles,int h,int used,String label){
    int x=0,y=h;
    for(var e:levels.entrySet())if(e.getValue()<y){x=e.getKey();y=e.getValue();}
    if(y==h)return complete();
    if(used>=MAX_ITEMS)return false;
    int end=levels.higherKey(x);
    for(Tile t:tiles){
      int prior=usedByField.getOrDefault(t.field,0);
      if(prior>=maxima.getOrDefault(t.field,MAX_ITEMS))continue;
      int a=Math.min(t.x.max,end-x),b=Math.min(t.y.max,h-y);
      for(int dx=a-a%t.x.step;dx>=t.x.min;dx-=t.x.step)
        for(int dy=b-b%t.y.step;dy>=t.y.min;dy-=t.y.step){
          if(++work>100000||Thread.currentThread().isInterrupted())throw new Pending(label+"배치 탐색이 중단되었습니다.");
          TreeMap<Integer,Integer> next=new TreeMap<>(levels);
          if(x+dx<end)next.put(x+dx,y);
          else if(next.get(end)==y+dy&&next.higherKey(end)!=null)next.remove(end);
          if(x>0&&next.lowerEntry(x).getValue()==y+dy)next.remove(x);
          else next.put(x,y+dy);
          usedByField.put(t.field,prior+1);
          if(place(next,tiles,h,used+1,label))return true;
          usedByField.put(t.field,prior);
        }
    }
    return false;
  }
}
