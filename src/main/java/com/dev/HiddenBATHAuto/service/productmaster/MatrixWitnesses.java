package com.dev.HiddenBATHAuto.service.productmaster;

import static com.dev.HiddenBATHAuto.service.productmaster.ProductStudioEngine.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.BooleanSupplier;

/** A single radio can consume only one of its expressions at a time.
 * Keep the UNION of witnesses per option, never a Cartesian product of mutually exclusive options.
 * This is local to a single projected price part, never the joint monetary replay. */
final class MatrixWitnesses {
  private MatrixWitnesses() {}
  private record Key(String predicates,String choice,List<Integer> slots) {}
  static List<Answer> reduce(Process p,Definition d,Question source,List<Answer> all,
      Set<String> exact,BooleanSupplier expired) {
    if (all.size()<2 || all.size()>1_000_000 || source.control()!=Control.NUMBER
        || !p.diagrams().isEmpty() || list(p.inputLimits()).stream().anyMatch(l->l.equalTo()!=null)
        || source.fields().stream().noneMatch(f->exact.contains(source.key()+":"+f.key())))return all;
    Set<String> owners=new HashSet<>();
    Set<Axis> axes=new LinkedHashSet<>();
    for(Term t:d.terms()){
      if(!ProductPricingEngine.matrix(t) || !list(t.adjustments()).isEmpty() || !list(t.multipliers()).isEmpty()
          || t.optionPricing()!=null || t.optionTarget()!=null || ProductPricingEngine.role(t)!=TermRole.PRICE)return all;
      owners.add(t.groupKey());
      for(Axis a:new Axis[]{t.xAxis(),t.yAxis()}) if(a!=null) {
        if(ProductStudioArithmetic.VALUE.equals(a.sourceField()) && !a.linked())axes.add(a);
        else if(!a.linked() || source.key().equals(a.sourceGroup(t.groupKey())))return all;
      }
    }
    if(owners.size()!=1 || axes.isEmpty())return all;
    Question owner=null;
    for(Question q:p.questions()) if(ProductStudioArithmetic.numeric(q)) {
      if(owners.contains(q.key()))owner=q;
      else for(Choice option:q.choices()) {
        var expr=option.numericValue().expression();
        if(ProductStudioArithmetic.references(expr).stream().noneMatch(t->source.key().equals(t.groupKey())))continue;
        // A pass-through radio can drive choice predicates, never a hidden quantity here.
        if(expr.size()!=1 || source.fields().stream().noneMatch(f->f.key().equals(expr.get(0).fieldKey())
            && !f.allowNegative() && f.required())) return all;
      }
    }
    if(owner==null)return all;
    for(var c:owner.choices()) for(var ref:ProductStudioArithmetic.references(c.numericValue().expression()))
      if(!source.key().equals(ref.groupKey()))return all;
    var predicates=ProductStudioEngine.predicates(p);
    if(predicates.stream().anyMatch(c->ProductStudioArithmetic.VALUE.equals(c.fieldKey())))return all;
    for(Term t:d.terms()) {
      if(list(t.conditions()).stream().anyMatch(c->ProductStudioArithmetic.VALUE.equals(c.fieldKey())))return all;
      predicates.addAll(list(t.conditions()));
    }
    var conditions=predicates.stream().filter(c->source.key().equals(c.groupKey())).distinct().toList();
    var used=new HashSet<Key>();
    List<Answer> result=new ArrayList<>();
    int n=0;
    for(Answer a:all){
      if((++n&255)==0 && expired.getAsBoolean())return all;
      String vector=signature(conditions,a);
      boolean retain=false;
      var input=Map.of(source.key(),a);
      for(Choice choice:owner.choices()){
        List<Integer> slots=new ArrayList<>();
        try {
          BigDecimal value=ProductStudioArithmetic.evaluate(choice.numericValue().expression(),input);
          if(value.signum()<0)return all;
          for(Axis axis:axes)slots.add(axis.zeroAt(value)?-2:ProductPricingEngine.index(axis,value));
        }catch(IllegalArgumentException ex){return all;}
        if(used.add(new Key(vector,choice.key(),slots)))retain=true;
      }
      if(retain)result.add(a);
      if(used.size()>MAX_SCENARIOS)return all;
    }
    return result;
  }
}
