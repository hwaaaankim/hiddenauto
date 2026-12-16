package com.dev.HiddenBATHAuto.dto.productmaster;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Product-local, versioned price formula; monetary arithmetic always uses decimal values. */
public final class ProductPricingDtos {
  private ProductPricingDtos() {}
  public enum TermType { FIXED, MULTIPLY, MATRIX_1D, MATRIX_2D }
  public enum TermRole { PRICE, FACTOR }
  public enum AdjustmentOperation { ADD, MULTIPLY }
  public record AdjustmentValue(AdjustmentOperation operation, BigDecimal value, boolean useInput) {
    public AdjustmentValue(AdjustmentOperation operation, BigDecimal value) { this(operation,value,false); }
  }
  /** Owner-local correction of a raw price, applied before its quantity/factor links. */
  public record PriceAdjustment(String key, String name, String groupKey, Axis axis,
      List<AdjustmentValue> values, AdjustmentValue above, boolean sameGroupOnly) {
    public PriceAdjustment(String key,String name,String groupKey,Axis axis,List<AdjustmentValue> values,AdjustmentValue above) { this(key,name,groupKey,axis,values,above,false); }
  }
  public enum MultiplierAggregation { EXACT_ONE, SUM, PRODUCT }
  public record MultiplierLink(String key, String name, List<String> termKeys,
      MultiplierAggregation aggregation) {
    public MultiplierLink(String key, String name, List<String> termKeys) {
      this(key, name, termKeys, null);
    }
  }
  public enum Threshold { LE, LT, GE, GT }
  public enum OutsidePolicy { ERROR, EDGE }
  public record Axis(String fieldKey, Threshold operator, List<BigDecimal> headers,
      List<Threshold> operators, OutsidePolicy outsidePolicy, BigDecimal zeroThrough) {
    public Axis(String fieldKey, Threshold operator, List<BigDecimal> headers,
        List<Threshold> operators, OutsidePolicy outsidePolicy) {
      this(fieldKey, operator, headers, operators, outsidePolicy, null);
    }
    public boolean linked() { return fieldKey != null && fieldKey.contains(":"); }
    public String sourceGroup(String owner) { return linked() ? fieldKey.substring(0, fieldKey.indexOf(':')) : owner; }
    public String sourceField() { return linked() ? fieldKey.substring(fieldKey.indexOf(':') + 1) : fieldKey; }
    public boolean zeroAt(BigDecimal value) { return zeroThrough != null && value.compareTo(zeroThrough) <= 0; }
    public Axis(String fieldKey, Threshold operator, List<BigDecimal> headers, List<Threshold> operators) {
      this(fieldKey, operator, headers, operators, null);
    }
    // Existing definitions and callers retain their axis-wide boundary behavior.
    public Axis(String fieldKey, Threshold operator, List<BigDecimal> headers) {
      this(fieldKey, operator, headers, null);
    }
    public Threshold operatorAt(int index) {
      return operators == null || operators.isEmpty() || operators.get(index) == null
          ? operator : operators.get(index);
    }
    public boolean usesEdgeOutside() { return outsidePolicy == OutsidePolicy.EDGE; }
  }
  public record Bundle(String key, String label, List<Field> fields) {}
  public record PricingGroup(Long groupId, String groupKey, String label, Control control,
      List<Bundle> bundles, List<Choice> choices) {}
  public record Term(String key, String name, String groupKey, String bundleKey,
      List<String> fieldKeys, TermType type, BigDecimal amount, Map<String, BigDecimal> rates,
      Axis xAxis, Axis yAxis, List<List<BigDecimal>> values, String match,
      List<Condition> conditions, List<String> choiceKeys, OptionRangePricing optionPricing,
      OptionTarget optionTarget, TermRole role, List<MultiplierLink> multipliers,
      List<PriceAdjustment> adjustments, List<Term> branches, BranchScope branchScope) {
    public Term(String key, String name, String groupKey, String bundleKey,
        List<String> fieldKeys, TermType type, BigDecimal amount, Map<String, BigDecimal> rates,
        Axis xAxis, Axis yAxis, List<List<BigDecimal>> values, String match,
        List<Condition> conditions, List<String> choiceKeys, OptionRangePricing optionPricing,
        OptionTarget optionTarget, TermRole role, List<MultiplierLink> multipliers,
        List<PriceAdjustment> adjustments, List<Term> branches) {
      this(key,name,groupKey,bundleKey,fieldKeys,type,amount,rates,xAxis,yAxis,values,match,conditions,
          choiceKeys,optionPricing,optionTarget,role,multipliers,adjustments,branches,null);
    }
    public Term(String key, String name, String groupKey, String bundleKey,
        List<String> fieldKeys, TermType type, BigDecimal amount, Map<String, BigDecimal> rates,
        Axis xAxis, Axis yAxis, List<List<BigDecimal>> values, String match,
        List<Condition> conditions, List<String> choiceKeys, OptionRangePricing optionPricing,
        OptionTarget optionTarget, TermRole role, List<MultiplierLink> multipliers,
        List<PriceAdjustment> adjustments) {
      this(key,name,groupKey,bundleKey,fieldKeys,type,amount,rates,xAxis,yAxis,values,match,
          conditions,choiceKeys,optionPricing,optionTarget,role,multipliers,adjustments,List.of());
    }
    public Term(String key, String name, String groupKey, String bundleKey,
        List<String> fieldKeys, TermType type, BigDecimal amount, Map<String, BigDecimal> rates,
        Axis xAxis, Axis yAxis, List<List<BigDecimal>> values, String match,
        List<Condition> conditions, List<String> choiceKeys, OptionRangePricing optionPricing,
        OptionTarget optionTarget, TermRole role, List<MultiplierLink> multipliers) {
      this(key, name, groupKey, bundleKey, fieldKeys, type, amount, rates, xAxis, yAxis,
          values, match, conditions, choiceKeys, optionPricing, optionTarget, role, multipliers, List.of());
    }
    public Term(String key, String name, String groupKey, String bundleKey,
        List<String> fieldKeys, TermType type, BigDecimal amount, Map<String, BigDecimal> rates,
        Axis xAxis, Axis yAxis, List<List<BigDecimal>> values, String match,
        List<Condition> conditions, List<String> choiceKeys, OptionRangePricing optionPricing,
        OptionTarget optionTarget) {
      this(key, name, groupKey, bundleKey, fieldKeys, type, amount, rates, xAxis, yAxis,
          values, match, conditions, choiceKeys, optionPricing, optionTarget, null, List.of());
    }
    public Term(String key, String name, String groupKey, String bundleKey,
        List<String> fieldKeys, TermType type, BigDecimal amount, Map<String, BigDecimal> rates,
        Axis xAxis, Axis yAxis, List<List<BigDecimal>> values, String match,
        List<Condition> conditions, List<String> choiceKeys, OptionRangePricing optionPricing) {
      this(key, name, groupKey, bundleKey, fieldKeys, type, amount, rates, xAxis, yAxis,
          values, match, conditions, choiceKeys, optionPricing, null);
    }
    public Term(String key, String name, String groupKey, String bundleKey,
        List<String> fieldKeys, TermType type, BigDecimal amount, Map<String, BigDecimal> rates,
        Axis xAxis, Axis yAxis, List<List<BigDecimal>> values, String match,
        List<Condition> conditions, List<String> choiceKeys) {
      this(key, name, groupKey, bundleKey, fieldKeys, type, amount, rates, xAxis, yAxis,
          values, match, conditions, choiceKeys, null);
    }
  }
  /** The chosen option being priced by a numeric term; independent options remain additive. */
  public record BranchScope(String ownerKey, List<Condition> conditions) {}
  public record OptionTarget(String groupKey, String choiceKey) {}
  /** One option term chooses exactly one price; the base amount is never added again. */
  public record OptionRangePricing(String groupKey, Axis axis, List<BigDecimal> amounts,
      BigDecimal aboveAmount) {}
  public record Definition(int schemaVersion, String schemaFingerprint, List<Term> terms,
      Map<String, Answer> testAnswers) {}
  public record Context(Long productId, long version, boolean ready, List<String> issues,
      Process process, Map<String, Answer> fixedAnswers, List<PricingGroup> groups,
      String schemaFingerprint, boolean registered, boolean stale, Definition definition) {}
  public record SaveRequest(Long version, @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using=PricingRequestDefinition.class) Definition definition) {}
  public record EvaluateRequest(@com.fasterxml.jackson.databind.annotation.JsonDeserialize(using=PricingRequestDefinition.class) Definition definition, Map<String, Answer> answers) {}
  public record CopyRequest(Long sourceProductId, Long version, Long sourceVersion) {}
  public record CopySource(Long productId, String productName, String catalogCode, long version) {}
  public record StatusRequest(List<Long> productIds) {}
  public record Status(Long productId, boolean registered, boolean ready, boolean stale,
      String message) {}
  public record FactorResult(String key, String name, BigDecimal value) {}
  public record MultiplierResult(String key, String name, MultiplierAggregation aggregation,
      List<FactorResult> terms, BigDecimal value) {}
  public record AdjustmentResult(String key, String name, String groupKey, String fieldKey,
      BigDecimal input, AdjustmentOperation operation, BigDecimal value, BigDecimal before,
      BigDecimal after, String range) {}
  public record TermResult(String key, String name, boolean applied, BigDecimal amount,
      String explanation, TermRole role, BigDecimal baseAmount, List<MultiplierResult> multipliers,
      List<AdjustmentResult> adjustments) {
    public TermResult(String key, String name, boolean applied, BigDecimal amount,
        String explanation, TermRole role, BigDecimal baseAmount, List<MultiplierResult> multipliers) {
      this(key, name, applied, amount, explanation, role, baseAmount, multipliers, List.of());
    }
    public TermResult(String key, String name, boolean applied, BigDecimal amount, String explanation) {
      this(key, name, applied, amount, explanation, TermRole.PRICE, amount, List.of());
    }
  }
  public record Calculation(BigDecimal total, boolean complete, List<String> errors,
      List<TermResult> terms, Evaluation evaluation) {}
  public record ActualCalculation(Long actualId, BigDecimal total, boolean complete,
      List<String> errors, List<TermResult> terms, Evaluation evaluation) {}
}
