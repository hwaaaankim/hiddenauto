package com.dev.HiddenBATHAuto.dto.productmaster;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Versioned, product-local question schema. Keys are opaque identifiers, never labels. */
public final class ProductStudioDtos {
  private ProductStudioDtos() {}

  public enum Control {
    RADIO,
    CHECKBOX,
    NUMBER,
    TEXT,
    TEXTAREA,
    FILE
  }

  public enum Operator {
    EQ,
    NE,
    GT,
    GE,
    LT,
    LE,
    RANGE,
    PRESENT,
    ABSENT
  }

  public enum Effect {
    SHOW,
    HIDE,
    ALLOW,
    REQUIRE,
    OPTIONAL,
    RENAME
  }

  public record Labels(String customer, String production, String management) {}

  public record Field(
      String key,
      Labels labels,
      String namePart,
      boolean required,
      boolean allowNegative,
      BigDecimal min,
      BigDecimal max,
      BigDecimal step,
      Integer minLength,
      Integer maxLength,
      String format,
      String unit,
      List<String> extensions,
      Integer minFiles,
      Integer maxFiles,
      Integer maxFileMB,
      String guide,
      String bundleKey,
      List<String> assetIds, String helpDisplay, String placeholder,
      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT) boolean useDefault) {
    public Field(
      String key,
      Labels labels,
      String namePart,
      boolean required,
      boolean allowNegative,
      BigDecimal min,
      BigDecimal max,
      BigDecimal step,
      Integer minLength,
      Integer maxLength,
      String format,
      String unit,
      List<String> extensions,
      Integer minFiles,
      Integer maxFiles,
      Integer maxFileMB,
      String guide,
      String bundleKey,
      List<String> assetIds, String helpDisplay, String placeholder) {
      this(key, labels, namePart, required, allowNegative, min, max, step, minLength, maxLength, format, unit, extensions, minFiles, maxFiles, maxFileMB, guide, bundleKey, assetIds, helpDisplay, placeholder, false);
    }

    public Field(
      String key,
      Labels labels,
      String namePart,
      boolean required,
      boolean allowNegative,
      BigDecimal min,
      BigDecimal max,
      BigDecimal step,
      Integer minLength,
      Integer maxLength,
      String format,
      String unit,
      List<String> extensions,
      Integer minFiles,
      Integer maxFiles,
      Integer maxFileMB,
      String guide,
      String bundleKey,
      List<String> assetIds, String helpDisplay) {
      this(key, labels, namePart, required, allowNegative, min, max, step, minLength, maxLength, format, unit, extensions, minFiles, maxFiles, maxFileMB, guide, bundleKey, assetIds, helpDisplay, null);
    }

    public Field(
      String key,
      Labels labels,
      String namePart,
      boolean required,
      boolean allowNegative,
      BigDecimal min,
      BigDecimal max,
      BigDecimal step,
      Integer minLength,
      Integer maxLength,
      String format,
      String unit,
      List<String> extensions,
      Integer minFiles,
      Integer maxFiles,
      Integer maxFileMB,
      String guide,
      String bundleKey,
      List<String> assetIds) {
      this(key, labels, namePart, required, allowNegative, min, max, step, minLength, maxLength, format, unit, extensions, minFiles, maxFiles, maxFileMB, guide, bundleKey, assetIds, "ALWAYS");
    }

    public Field(
        String key, Labels labels, String namePart, boolean required, boolean allowNegative,
        BigDecimal min, BigDecimal max, BigDecimal step, Integer minLength, Integer maxLength,
        String format, String unit, List<String> extensions, Integer minFiles, Integer maxFiles,
        Integer maxFileMB, String guide) {
      this(key, labels, namePart, required, allowNegative, min, max, step, minLength, maxLength,
          format, unit, extensions, minFiles, maxFiles, maxFileMB, guide, null, List.of());
    }

    public Field(
        String key,
        Labels labels,
        String namePart,
        boolean required,
        boolean allowNegative,
        BigDecimal min,
        BigDecimal max,
        BigDecimal step,
        Integer minLength,
        Integer maxLength,
        String format,
        String unit,
        List<String> extensions,
        Integer minFiles,
        Integer maxFiles,
        Integer maxFileMB) {
      this(
          key,
          labels,
          namePart,
          required,
          allowNegative,
          min,
          max,
          step,
          minLength,
          maxLength,
          format,
          unit,
          extensions,
          minFiles,
          maxFiles,
          maxFileMB,
          null);
    }
  }

  /** Infix tokens; no script evaluation. References use stable question/field keys. */
  public record ArithmeticToken(String kind, String groupKey, String fieldKey, BigDecimal value) {}
  public record NumericValue(List<ArithmeticToken> expression) {}

  public record OptionBadge(String text, String shape, String textColor, String backgroundColor) {}
  public record OptionBadgeEdit(String questionKey, String choiceKey, OptionBadge badge) {}
  public record OptionBadgesSave(Long version, List<OptionBadgeEdit> badges) {}

  public record Choice(
      String key, Labels labels, String namePart, List<String> assetIds, String guide, String helpDisplay, NumericValue numericValue,
      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY) List<String> excludes,
      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) OptionBadge badge) {
    public Choice(String key, Labels labels, String namePart, List<String> assetIds, String guide, String helpDisplay, NumericValue numericValue, List<String> excludes) {
      this(key, labels, namePart, assetIds, guide, helpDisplay, numericValue, excludes, null);
    }
    public Choice(String key, Labels labels, String namePart, List<String> assetIds, String guide, String helpDisplay, NumericValue numericValue) {
      this(key, labels, namePart, assetIds, guide, helpDisplay, numericValue, null);
    }
    public Choice(
      String key, Labels labels, String namePart, List<String> assetIds, String guide, String helpDisplay) {
      this(key, labels, namePart, assetIds, guide, helpDisplay, null);
    }

    public Choice(
      String key, Labels labels, String namePart, List<String> assetIds, String guide) {
      this(key, labels, namePart, assetIds, guide, "ALWAYS");
    }

    public Choice(String key, Labels labels, String namePart, List<String> assetIds) {
      this(key, labels, namePart, assetIds, null);
    }
  }

  public record GroupEdit(
      Long id,
      Long version,
      Labels labels,
      String role,
      Control control,
      boolean nonStandard,
      boolean includeInName,
      boolean active,
      String question,
      String guide,
      List<Field> fields,
      Boolean askQuestion,
      boolean priceImpact, String helpDisplay, boolean diagramResponse) {
    public GroupEdit(Long id, Long version, Labels labels, String role, Control control, boolean nonStandard, boolean includeInName, boolean active, String question, String guide, List<Field> fields, Boolean askQuestion, boolean priceImpact, String helpDisplay) {
      this(id, version, labels, role, control, nonStandard, includeInName, active, question, guide, fields, askQuestion, priceImpact, helpDisplay, false);
    }
    public GroupEdit(
      Long id,
      Long version,
      Labels labels,
      String role,
      Control control,
      boolean nonStandard,
      boolean includeInName,
      boolean active,
      String question,
      String guide,
      List<Field> fields,
      Boolean askQuestion,
      boolean priceImpact) {
      this(id, version, labels, role, control, nonStandard, includeInName, active, question, guide, fields, askQuestion, priceImpact, "ALWAYS");
    }

    public GroupEdit(
        Long id,
        Long version,
        Labels labels,
        String role,
        Control control,
        boolean nonStandard,
        boolean includeInName,
        boolean active,
        String question,
        String guide,
        List<Field> fields) {
      this(
          id,
          version,
          labels,
          role,
          control,
          nonStandard,
          includeInName,
          active,
          question,
          guide,
          fields,
          null,
          false);
    }
  }

  public record ValueEdit(
      Long id, Long version, Labels labels, String namePart, boolean active, String guide, String helpDisplay, List<String> excludes, OptionBadge badge) {
    public ValueEdit(Long id, Long version, Labels labels, String namePart, boolean active, String guide, String helpDisplay, List<String> excludes) {
      this(id,version,labels,namePart,active,guide,helpDisplay,excludes,null);
    }
    public ValueEdit(
      Long id, Long version, Labels labels, String namePart, boolean active, String guide) {
      this(id, version, labels, namePart, active, guide, "ALWAYS", null);
    }

    public ValueEdit(Long id, Long version, Labels labels, String namePart, boolean active) {
      this(id, version, labels, namePart, active, null);
    }
  }

  public record ValueView(
      Long id,
      long version,
      String key,
      Labels labels,
      String namePart,
      boolean active,
      List<AssetView> assets,
      String guide, String helpDisplay, List<String> excludes, OptionBadge badge) {
    public ValueView(Long id,long version,String key,Labels labels,String namePart,boolean active,List<AssetView> assets,String guide,String helpDisplay,List<String> excludes) {
      this(id,version,key,labels,namePart,active,assets,guide,helpDisplay,excludes,null);
    }
    public ValueView(
      Long id,
      long version,
      String key,
      Labels labels,
      String namePart,
      boolean active,
      List<AssetView> assets,
      String guide) {
      this(id, version, key, labels, namePart, active, assets, guide, "ALWAYS", null);
    }

    public ValueView(
        Long id,
        long version,
        String key,
        Labels labels,
        String namePart,
        boolean active,
        List<AssetView> assets) {
      this(id, version, key, labels, namePart, active, assets, null);
    }
  }

  public record GroupView(
      Long id,
      long version,
      String key,
      Labels labels,
      String role,
      Control control,
      boolean nonStandard,
      boolean includeInName,
      boolean active,
      String question,
      String guide,
      List<Field> fields,
      List<ValueView> values,
      List<AssetView> assets,
      boolean askQuestion,
      boolean priceImpact,
      boolean definitionLocked, String helpDisplay, boolean diagramResponse) {
    public GroupView(Long id, long version, String key, Labels labels, String role, Control control, boolean nonStandard, boolean includeInName, boolean active, String question, String guide, List<Field> fields, List<ValueView> values, List<AssetView> assets, boolean askQuestion, boolean priceImpact, boolean definitionLocked, String helpDisplay) {
      this(id, version, key, labels, role, control, nonStandard, includeInName, active, question, guide, fields, values, assets, askQuestion, priceImpact, definitionLocked, helpDisplay, false);
    }
    public GroupView(
      Long id,
      long version,
      String key,
      Labels labels,
      String role,
      Control control,
      boolean nonStandard,
      boolean includeInName,
      boolean active,
      String question,
      String guide,
      List<Field> fields,
      List<ValueView> values,
      List<AssetView> assets,
      boolean askQuestion,
      boolean priceImpact,
      boolean definitionLocked) {
      this(id, version, key, labels, role, control, nonStandard, includeInName, active, question, guide, fields, values, assets, askQuestion, priceImpact, definitionLocked, "ALWAYS");
    }

    public GroupView(
        Long id, long version, String key, Labels labels, String role, Control control,
        boolean nonStandard, boolean includeInName, boolean active, String question, String guide,
        List<Field> fields, List<ValueView> values, List<AssetView> assets,
        boolean askQuestion, boolean priceImpact) {
      this(id, version, key, labels, role, control, nonStandard, includeInName, active,
          question, guide, fields, values, assets, askQuestion, priceImpact, false);
    }

    public GroupView(
        Long id,
        long version,
        String key,
        Labels labels,
        String role,
        Control control,
        boolean nonStandard,
        boolean includeInName,
        boolean active,
        String question,
        String guide,
        List<Field> fields,
        List<ValueView> values,
        List<AssetView> assets) {
      this(
          id,
          version,
          key,
          labels,
          role,
          control,
          nonStandard,
          includeInName,
          active,
          question,
          guide,
          fields,
          values,
          assets,
          true,
          false);
    }
  }

  public record GroupSelection(Long groupId, List<Long> valueIds, Map<String, Object> inputs) {}

  /**
   * Prefix/suffix are conditional on a non-empty name part. before is emitted only between parts.
   */
  public record NameToken(Long groupId, String before, String prefix, String suffix) {}

  public record Variant(Long groupId, List<Long> valueIds, Map<String, Object> inputs) {}

  public record GenerateRequest(
      List<GroupSelection> groups,
      List<NameToken> nameTokens,
      int offset,
      int limit,
      boolean nonStandard, Map<Long,List<Long>> categoryMembers) {
    public GenerateRequest(List<GroupSelection> groups,List<NameToken> nameTokens,int offset,int limit,boolean nonStandard) {
      this(groups,nameTokens,offset,limit,nonStandard,null);
    }
    public GenerateRequest(
        List<GroupSelection> groups, List<NameToken> nameTokens, int offset, int limit) {
      this(groups, nameTokens, offset, limit, false);
    }
  }

  public record PreviewRow(
      String key,
      String productName,
      List<Variant> variants,
      Long duplicateId,
      String duplicateName,
      List<String> errors) {}

  public record Preview(
      long combinations, int offset, int limit, List<PreviewRow> rows, String definitionStamp) {}

  public record RegistrationRow(
      String key,
      String productName,
      int initialStock,
      List<String> assetIds,
      BigDecimal productionHours,
      BigDecimal unitPrice,
      Long faqTopicId, String confirmationMessage) {
    public RegistrationRow(
      String key,
      String productName,
      int initialStock,
      List<String> assetIds,
      BigDecimal productionHours,
      BigDecimal unitPrice,
      Long faqTopicId) {
      this(key, productName, initialStock, assetIds, productionHours, unitPrice, faqTopicId, null);
    }

    public RegistrationRow(
        String key, String productName, int initialStock, List<String> assetIds) {
      this(key, productName, initialStock, assetIds, null, null, null);
    }
  }

  public record RegisterRequest(
      GenerateRequest generation, String definitionStamp, List<RegistrationRow> rows,
      List<com.dev.HiddenBATHAuto.service.productmaster.ProductSeriesPresentationService.Edit> seriesPresentations) {
    public RegisterRequest(GenerateRequest generation, String definitionStamp, List<RegistrationRow> rows) {
      this(generation,definitionStamp,rows,null);
    }
  }

  public record ProductEdit(
      Long version,
      String productName,
      String description,
      String status,
      List<Variant> variants,
      List<NameToken> nameTokens,
      List<String> assetIds,
      BigDecimal productionHours,
      BigDecimal unitPrice,
      Long faqTopicId, String confirmationMessage, Map<Long,List<Long>> categoryMembers, List<Long> orderQuestionIds) {
    public ProductEdit(Long version,String productName,String description,String status,List<Variant> variants,
        List<NameToken> nameTokens,List<String> assetIds,BigDecimal productionHours,BigDecimal unitPrice,Long faqTopicId,
        String confirmationMessage,Map<Long,List<Long>> categoryMembers) {
      this(version,productName,description,status,variants,nameTokens,assetIds,productionHours,unitPrice,faqTopicId,
          confirmationMessage,categoryMembers,null);
    }
    public ProductEdit(Long version,String productName,String description,String status,List<Variant> variants,
        List<NameToken> nameTokens,List<String> assetIds,BigDecimal productionHours,BigDecimal unitPrice,Long faqTopicId,String confirmationMessage) {
      this(version,productName,description,status,variants,nameTokens,assetIds,productionHours,unitPrice,faqTopicId,confirmationMessage,null);
    }
    public ProductEdit(
      Long version,
      String productName,
      String description,
      String status,
      List<Variant> variants,
      List<NameToken> nameTokens,
      List<String> assetIds,
      BigDecimal productionHours,
      BigDecimal unitPrice,
      Long faqTopicId) {
      this(version, productName, description, status, variants, nameTokens, assetIds, productionHours, unitPrice, faqTopicId, null);
    }

    public ProductEdit(
        Long version,
        String productName,
        String description,
        String status,
        List<Variant> variants,
        List<NameToken> nameTokens,
        List<String> assetIds) {
      this(
          version,
          productName,
          description,
          status,
          variants,
          nameTokens,
          assetIds,
          null,
          null,
          null);
    }
  }

  public record NumberCase(String key, String name, List<Condition> conditions, String guide, String helpDisplay) {
    public NumberCase(String key, String name, List<Condition> conditions, String guide) {this(key,name,conditions,guide,"ALWAYS");}
  }

  public record Condition(
      String groupKey,
      String fieldKey,
      Operator operator,
      List<String> choiceKeys,
      String text,
      BigDecimal lower,
      BigDecimal upper,
      boolean lowerInclusive,
      boolean upperInclusive) {}

  public record Action(
      String targetKey, Effect effect, List<String> choiceKeys, String questionText) {
    public Action(String targetKey, Effect effect, List<String> choiceKeys) {
      this(targetKey, effect, choiceKeys, null);
    }
  }

  public record Rule(
      String key, String name, String match, List<Condition> conditions, List<Action> actions) {}

  public record Question(
      String key,
      Long groupId,
      Labels labels,
      Control control,
      boolean fixed,
      boolean visible,
      boolean required,
      boolean requireRule,
      String question,
      String guide,
      List<Choice> choices,
      List<Field> fields,
      List<String> assetIds,
      List<NumberCase> numberCases,
      Answer preset, String helpDisplay) {
    public Question(
      String key,
      Long groupId,
      Labels labels,
      Control control,
      boolean fixed,
      boolean visible,
      boolean required,
      boolean requireRule,
      String question,
      String guide,
      List<Choice> choices,
      List<Field> fields,
      List<String> assetIds,
      List<NumberCase> numberCases,
      Answer preset) {
      this(key, groupId, labels, control, fixed, visible, required, requireRule, question, guide, choices, fields, assetIds, numberCases, preset, "ALWAYS");
    }

    public Question(
        String key,
        Long groupId,
        Labels labels,
        Control control,
        boolean fixed,
        boolean visible,
        boolean required,
        boolean requireRule,
        String question,
        String guide,
        List<Choice> choices,
        List<Field> fields,
        List<String> assetIds,
        List<NumberCase> numberCases) {
      this(
          key,
          groupId,
          labels,
          control,
          fixed,
          visible,
          required,
          requireRule,
          question,
          guide,
          choices,
          fields,
          assetIds,
          numberCases,
          null);
    }

    public Question(
        String key,
        Long groupId,
        Labels labels,
        Control control,
        boolean fixed,
        boolean visible,
        boolean required,
        boolean requireRule,
        String question,
        String guide,
        List<Choice> choices,
        List<Field> fields,
        List<String> assetIds) {
      this(
          key,
          groupId,
          labels,
          control,
          fixed,
          visible,
          required,
          requireRule,
          question,
          guide,
          choices,
          fields,
          assetIds,
          List.of());
    }
  }

  /** Bounds are independent from question visibility and branching. Null sourceKey means static. */
  public record LimitCase(
      String key, String name, List<Condition> conditions, BigDecimal min, BigDecimal max) {}

  public record InputLimit(
      String key, String name, String targetKey, List<String> fieldKeys, String aggregation,
      BigDecimal min, BigDecimal max, String sourceKey, List<LimitCase> cases, List<ArithmeticToken> equalTo) {
    public InputLimit(
      String key, String name, String targetKey, List<String> fieldKeys, String aggregation,
      BigDecimal min, BigDecimal max, String sourceKey, List<LimitCase> cases) {
      this(key, name, targetKey, fieldKeys, aggregation, min, max, sourceKey, cases, null);
    }
}

  public record InputNotice(
      String key, String targetKey, String fieldKey, String message, String mode,
      List<Condition> conditions, String helpDisplay) {
    public InputNotice(String key, String targetKey, String fieldKey, String message, String mode, List<Condition> conditions) {
      this(key,targetKey,fieldKey,message,mode,conditions,"ALWAYS");
    }
  }

  public record Process(
      int schemaVersion, List<Question> questions, List<Rule> rules,
      List<InputLimit> inputLimits, List<InputNotice> notices, String confirmationMessage,
      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY) Map<String, ProductDiagramDtos.Config> diagrams) {
    public Process { diagrams = diagrams == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(diagrams)); }
    public Process(int schemaVersion, List<Question> questions, List<Rule> rules, List<InputLimit> inputLimits, List<InputNotice> notices, String confirmationMessage) {
      this(schemaVersion, questions, rules, inputLimits, notices, confirmationMessage, Map.of());
    }
    public Process(
      int schemaVersion, List<Question> questions, List<Rule> rules,
      List<InputLimit> inputLimits, List<InputNotice> notices) {
      this(schemaVersion, questions, rules, inputLimits, notices, null);
    }

    public Process(int schemaVersion, List<Question> questions, List<Rule> rules) {
      this(schemaVersion, questions, rules, List.of(), List.of());
    }
  }

  public record ProcessSave(Long version, Process process, boolean publish) {}

  public record Answer(List<String> choices, Map<String, Object> fields, @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) ProductDiagramDtos.Layout diagram) {
    public Answer(List<String> choices, Map<String, Object> fields) { this(choices, fields, null); }
  }

  public record EvaluateRequest(Process process, Map<String, Answer> answers) {}

  public record QuestionState(
      Question question,
      boolean visible,
      boolean required,
      List<String> allowed,
      Answer answer,
      List<String> errors,
      List<String> matchedRules,
      List<String> notices) {
    public QuestionState(
        Question question, boolean visible, boolean required, List<String> allowed, Answer answer,
        List<String> errors, List<String> matchedRules) {
      this(question, visible, required, allowed, answer, errors, matchedRules, List.of());
    }
  }

  public record Evaluation(
      List<QuestionState> questions,
      Map<String, Answer> answers,
      List<String> errors,
      boolean complete) {}

  public record BranchDetail(long occurrences, String example, List<String> ruleKeys, String sourceKey) {}

  public record Issue(String severity, String code, String location, String message, String target,
      @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
      BranchDetail detail) {
    public Issue(String severity, String code, String location, String message, String target) {
      this(severity, code, location, message, target, null);
    }
    public Issue(String severity, String code, String location, String message) {
      this(severity, code, location, message, null);
    }
  }

  public record Validation(boolean valid, boolean exhaustive, long scenarios, List<Issue> issues) {}

  public record AssetView(
      String id, String name, String type, long size, String url, boolean image) {}

  public record CompositionReview(String outcome, boolean processRequired, boolean existingFlowValidated,
      long scenarios, List<Long> pendingGroupIds, List<Issue> issues) {}

  public record SummaryOption(String role, Long groupId, boolean visible) {}
  public record SummaryEdit(long version, List<SummaryOption> options) {}

  public record ProductView(
      Long id,
      long version,
      String productName,
      String productCode,
      String catalogCode,
      String token,
      boolean nonStandard,
      String status,
      String registrationStatus,
      int stock,
      String description,
      List<Variant> variants,
      List<NameToken> nameTokens,
      Process process,
      List<AssetView> assets,
      List<AssetView> processAssets,
      List<GroupView> groups,
      BigDecimal productionHours,
      BigDecimal unitPrice,
      Long faqTopicId,
      long actualCount,
      int unallocatedStock,
      List<Issue> compositionWarnings,
      CompositionReview compositionReview, List<SummaryOption> summaryOptions, List<GroupView> orderQuestions) {
    public ProductView(
        Long id,
        long version,
        String productName,
        String productCode,
        String catalogCode,
        String token,
        boolean nonStandard,
        String status,
        String registrationStatus,
        int stock,
        String description,
        List<Variant> variants,
        List<NameToken> nameTokens,
        Process process,
        List<AssetView> assets,
        List<AssetView> processAssets,
        List<GroupView> groups) {
      this(
          id,
          version,
          productName,
          productCode,
          catalogCode,
          token,
          nonStandard,
          status,
          registrationStatus,
          stock,
          description,
          variants,
          nameTokens,
          process,
          assets,
          processAssets,
          groups,
          null,
          null,
          null,
          0,
          0,
          List.of(),
          null, List.of(), List.of());
    }
  }

  public record InputFilter(
      Long groupId, String fieldKey, BigDecimal min, BigDecimal max, String contains) {}

  public record ProductFilter(
      boolean nonStandard,
      String keyword,
      String status,
      Map<Long, List<Long>> options,
      List<Long> customGroups,
      List<InputFilter> inputs,
      int page,
      int size,
      Integer minActualCount,
      Integer maxActualCount) {
    public ProductFilter(
        boolean nonStandard,
        String keyword,
        String status,
        Map<Long, List<Long>> options,
        List<Long> customGroups,
        List<InputFilter> inputs,
        int page,
        int size) {
      this(nonStandard, keyword, status, options, customGroups, inputs, page, size, null, null);
    }
  }

  public record ProductPage(
      List<ProductView> content, long totalElements, int totalPages, int page, int size) {}

  public record PublicProduct(
      String productName,
      String catalogCode,
      String status,
      List<AssetView> assets,
      List<String> productAssetIds,
      Process process,
      BigDecimal productionHours,
      BigDecimal unitPrice,
      Long faqTopicId) {
    public PublicProduct(
        String productName,
        String catalogCode,
        String status,
        List<AssetView> assets,
        List<String> productAssetIds,
        Process process) {
      this(productName, catalogCode, status, assets, productAssetIds, process, null, null, null);
    }
  }

  public record CatalogHelp(String label, String guide, List<AssetView> assets, String helpDisplay) {}
  public record CatalogOption(String key, String label, List<AssetView> assets, String guide, String helpDisplay, List<CatalogHelp> helpSections) {
    public CatalogOption(String key, String label, List<AssetView> assets, String guide, String helpDisplay) {this(key,label,assets,guide,helpDisplay,List.of());}
    public CatalogOption(String key, String label, List<AssetView> assets, String guide) {this(key,label,assets,guide,"ALWAYS");}
    public CatalogOption(String key, String label, List<AssetView> assets) {
      this(key, label, assets, null);
    }
  }

  public record CatalogStep(
      Long groupId, String label, List<CatalogOption> options, List<AssetView> assets) {}

  public record CatalogItem(
      String productName, String catalogCode, String token, boolean nonStandard, String status) {}

  public record CatalogResult(
      CatalogStep next, long total, List<CatalogItem> products, int page, int totalPages) {}
}
