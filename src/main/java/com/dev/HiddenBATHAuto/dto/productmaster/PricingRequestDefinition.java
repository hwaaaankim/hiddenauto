package com.dev.HiddenBATHAuto.dto.productmaster;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.Definition;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.util.TokenBuffer;
import java.io.IOException;
import java.util.Set;
import java.util.regex.Pattern;

/** Check the original wire spelling before Jackson converts "+1", " 1" or "1e3" to BigDecimal.
 * Only incoming editor requests use this reader. Persisted formulas use the original reader.
 * Precision, role, legacy amounts and sign are checked again by the domain validators.
 */
public final class PricingRequestDefinition extends JsonDeserializer<Definition> {
  private static final Pattern NUMBER = Pattern.compile("-?[0-9]+(?:[.][0-9]{1,6})?");
  private static final Set<String> FIELDS = Set.of("amount","amounts","aboveAmount","values","value","rates","headers","zeroThrough");

  @Override public Definition deserialize(JsonParser parser, DeserializationContext context) throws IOException {
    if (!parser.isExpectedStartObjectToken()) return (Definition)context.handleUnexpectedToken(Definition.class,parser);
    try (TokenBuffer buffer = new TokenBuffer(parser,context)) {
      int depth=0;
      do {
        JsonToken token=parser.currentToken();
        if (token==null) throw JsonMappingException.from(parser,"가격식이 끝까지 전달되지 않았습니다.");
        if (token.isStructStart()) depth++;
        if (token.isStructEnd()) depth--;
        if (token.isScalarValue() && token!=JsonToken.VALUE_NULL && numericSlot(parser.getParsingContext())) {
          String raw=parser.getText();
          if (raw.length()>64 || !NUMBER.matcher(raw).matches())
            throw JsonMappingException.from(parser,parser.getParsingContext().pathAsPointer()
                +" 가격식 숫자 형식 오류입니다. 공백·기호·지수 표기를 제외하고 차감 금액은 -5000처럼 입력하세요.");
        }
        if (token==JsonToken.VALUE_NUMBER_FLOAT) buffer.writeNumber(parser.getDecimalValue());
        else buffer.copyCurrentEvent(parser);
        if (depth>0) parser.nextToken();
      } while(depth>0);
      try (JsonParser copy=buffer.asParser(parser)) {
        copy.nextToken();
        return context.readValue(copy,Definition.class);
      }
    }
  }

  private static boolean numericSlot(JsonStreamContext cursor) {
    while(cursor!=null && cursor.inArray()) cursor=cursor.getParent();
    if(cursor==null) return false;
    String field=cursor.getCurrentName();
    boolean number=field!=null && FIELDS.contains(field);
    if(!number && cursor.getParent()!=null) number="rates".equals(cursor.getParent().getCurrentName());
    if(!number) return false;
    for(JsonStreamContext c=cursor;c!=null;c=c.getParent()) {
      if("testAnswers".equals(c.getCurrentName())) return false;
      if("terms".equals(c.getCurrentName())) return true;
    }
    return false;
  }
}
