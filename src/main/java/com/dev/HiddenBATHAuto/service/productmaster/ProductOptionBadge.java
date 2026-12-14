package com.dev.HiddenBATHAuto.service.productmaster;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

/** Presentation only: never used as an answer key or a price/branch condition. */
public final class ProductOptionBadge {
  private ProductOptionBadge() {}
  public static OptionBadge read(String value, ProductStudioJson json) {
    return value == null || value.isBlank() || "null".equals(value) ? null : normalize(json.read(value, OptionBadge.class));
  }
  public static OptionBadge normalize(OptionBadge badge) {
    if (badge == null || badge.text() == null || badge.text().isBlank()) return null;
    String text = Normalizer.normalize(badge.text().trim(), Normalizer.Form.NFC);
    if (text.codePointCount(0, text.length()) > 6 || text.codePoints().anyMatch(Character::isISOControl))
      throw new IllegalArgumentException("뱃지 문구는 줄바꿈 없이 1~6글자로 입력해 주세요.");
    String shape = badge.shape() == null || badge.shape().isBlank() ? "PILL" : badge.shape();
    if (!Set.of("PILL", "ROUND", "RECT").contains(shape))
      throw new IllegalArgumentException("뱃지 형태를 확인해 주세요.");
    return new OptionBadge(text, shape, color(badge.textColor(), "#000000"), color(badge.backgroundColor(), "#ffffff"));
  }
  public static Process apply(Process process, List<OptionBadgeEdit> edits) {
    if (process == null || edits == null || edits.isEmpty() || edits.size() > 200)
      throw new IllegalArgumentException("한 번에 1~200개 보기의 뱃지를 수정해 주세요.");
    Map<String,OptionBadge> changes = new LinkedHashMap<>();
    for (OptionBadgeEdit edit : edits) {
      if (edit == null || edit.questionKey() == null || edit.choiceKey() == null)
        throw new IllegalArgumentException("뱃지를 수정할 질문과 보기를 확인해 주세요.");
      String key = edit.questionKey()+"|"+edit.choiceKey();
      if (changes.containsKey(key)) throw new IllegalArgumentException("같은 보기의 뱃지가 중복되었습니다.");
      changes.put(key,normalize(edit.badge()));
    }
    List<Question> questions = new ArrayList<>();
    for (Question q : process.questions()) {
      List<Choice> choices = new ArrayList<>();
      boolean edited = false;
      for (Choice c : q.choices() == null ? List.<Choice>of() : q.choices()) {
        String key = q.key()+"|"+c.key();
        if (!changes.containsKey(key)) { choices.add(c); continue; }
        if (q.fixed() || !(q.control() == Control.RADIO || q.control() == Control.CHECKBOX))
          throw new IllegalArgumentException("고객이 선택하는 비규격 답변의 뱃지만 수정할 수 있습니다.");
        edited = true;
        choices.add(new Choice(c.key(),c.labels(),c.namePart(),c.assetIds(),c.guide(),c.helpDisplay(),c.numericValue(),c.excludes(),changes.remove(key)));
      }
      if (!edited) { questions.add(q); continue; }
      questions.add(new Question(q.key(),q.groupId(),q.labels(),q.control(),q.fixed(),q.visible(),q.required(),q.requireRule(),q.question(),q.guide(),List.copyOf(choices),q.fields(),q.assetIds(),q.numberCases(),q.preset(),q.helpDisplay()));
    }
    if (!changes.isEmpty()) throw new IllegalArgumentException("삭제되었거나 현재 제품에 없는 보기입니다. 화면을 새로 열어 주세요.");
    return new Process(process.schemaVersion(),List.copyOf(questions),process.rules(),process.inputLimits(),process.notices(),process.confirmationMessage(),process.diagrams());
  }
  private static String color(String value, String fallback) {
    if (value == null || value.isBlank()) return fallback;
    if (!value.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("뱃지 색상을 올바르게 선택해 주세요.");
    return value.toLowerCase(Locale.ROOT);
  }
}
