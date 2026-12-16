package com.dev.HiddenBATHAuto.service.productmaster;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.*;
import java.math.BigDecimal;
import java.util.*;

/** Stored fractional won amounts may survive an edit, but cannot be introduced or moved. */
final class ProductPricingInput {
  private ProductPricingInput() {}

  static void check(Definition draft, Definition saved) {
    if (draft == null) throw new IllegalArgumentException("가격계산식이 필요합니다.");
    checkTerms(draft.terms(), saved == null ? null : saved.terms(), "");
  }

  private static <T> List<T> rows(List<T> source) { return source == null ? List.of() : source; }
  private static <T> T at(List<T> source, int index) {
    return source == null || index >= source.size() ? null : source.get(index);
  }

  private static void won(BigDecimal value, BigDecimal saved, String where) {
    if (value == null || value.stripTrailingZeros().scale() <= 0) return;
    if (saved != null && value.signum() >= 0 && saved.compareTo(value) == 0) return;
    throw new IllegalArgumentException(where + " — 새 금액은 원 단위 정수만 입력하세요. 예: -5000. 기존 소수 금액은 그대로 유지할 수 있습니다.");
  }

  private static boolean sameAxis(Axis x,Axis y) {
    if (x==null || y==null) return x==y;
    if (!Objects.equals(x.fieldKey(),y.fieldKey()) || x.operator()!=y.operator()
        || x.usesEdgeOutside()!=y.usesEdgeOutside()
        || (x.zeroThrough()==null ? y.zeroThrough()!=null : y.zeroThrough()==null || x.zeroThrough().compareTo(y.zeroThrough())!=0)
        || rows(x.headers()).size()!=rows(y.headers()).size()) return false;
    for(int i=0;i<rows(x.headers()).size();i++) {
      BigDecimal left=x.headers().get(i), right=y.headers().get(i);
      if(left==null || right==null || left.compareTo(right)!=0
          || Objects.requireNonNullElse(at(x.operators(),i),x.operator()==null?Threshold.LE:x.operator())
             !=Objects.requireNonNullElse(at(y.operators(),i),y.operator()==null?Threshold.LE:y.operator())) return false;
    }
    return true;
  }

  private static void checkTerms(List<Term> terms, List<Term> previous, String parent) {
    Map<String,Term> lookup = new HashMap<>();
    for (Term old : rows(previous)) if (old != null) lookup.put(old.key(),old);
    for (Term term : rows(terms)) {
      if (term == null) continue;
      String path = parent + term.name();
      Term old = lookup.get(term.key());
      if (old != null && (!Objects.equals(old.groupKey(),term.groupKey()) || old.type()!=term.type()
          || ProductPricingEngine.role(old)!=ProductPricingEngine.role(term))) old=null;
      checkTerms(term.branches(), old==null ? null : old.branches(), path+" / ");
      if (ProductPricingEngine.role(term)!=TermRole.PRICE) continue;
      // Common corrections belong to the parent even when its amounts come from branches.
      checkAdjustments(term,old,path);
      if (!rows(term.branches()).isEmpty()) continue;
      if (term.type()==TermType.FIXED) won(term.amount(),old==null?null:old.amount(),path+" 고정금액");
      if (ProductPricingEngine.matrix(term)) {
        if(old!=null && (!sameAxis(old.xAxis(),term.xAxis()) || !sameAxis(old.yAxis(),term.yAxis()))) old=null;
        for (int i=0;i<rows(term.values()).size();i++) {
          List<BigDecimal> row=rows(term.values().get(i));
          List<BigDecimal> prior=old==null?null:at(old.values(),i);
          for (int k=0;k<row.size();k++) {
            BigDecimal value=row.get(k);
            if (value!=null && value.stripTrailingZeros().scale()>0)
              won(value,at(prior,k),path+" 가격표 "+(i+1)+"행 "+(k+1)+"열");
          }
        }
      }
      var option=term.optionPricing();
      if (option!=null) {
        var prior=old==null?null:old.optionPricing();
        if(prior!=null && (!Objects.equals(prior.groupKey(),option.groupKey()) || !sameAxis(prior.axis(),option.axis()))) prior=null;
        for(int i=0;i<rows(option.amounts()).size();i++)
          won(option.amounts().get(i),prior==null?null:at(prior.amounts(),i),path+" 옵션 "+(i+1)+"구간");
        won(option.aboveAmount(),prior==null?null:prior.aboveAmount(),path+" 마지막 기준 초과");
      }
    }
  }

  private static void checkAdjustments(Term term, Term old, String path) {
      for (PriceAdjustment a: rows(term.adjustments())) {
        if (a==null) continue;
        var prior=old==null?null:rows(old.adjustments()).stream()
            .filter(x->x!=null && Objects.equals(x.key(),a.key()) && Objects.equals(x.groupKey(),a.groupKey()) && sameAxis(x.axis(),a.axis())).findFirst().orElse(null);
        for (int i=0;i<=rows(a.values()).size();i++) {
          boolean last=i==rows(a.values()).size();
          var value=last?a.above():a.values().get(i);
          if(value==null || value.operation()!=AdjustmentOperation.ADD || value.useInput()) continue;
          var oldValue=prior==null?null:last?prior.above():at(prior.values(),i);
          won(value.value(),oldValue==null || oldValue.operation()!=AdjustmentOperation.ADD || oldValue.useInput()?null:oldValue.value(),
              path+" / "+a.name()+" "+(last?"마지막 기준 초과":(i+1)+"구간"));
        }
      }
  }
}
