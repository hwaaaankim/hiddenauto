package com.dev.HiddenBATHAuto.service.productmaster;

import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Process;
import com.dev.HiddenBATHAuto.model.productmaster.ProductMaster;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

/** Failure-only diagnostics. Never receives customer answers, tokens, or identity. */
final class ProductStudioCustomerDiagnostics {
  private static final Logger LOG = LoggerFactory.getLogger(ProductStudioCustomerDiagnostics.class);
  private static final String ENGINE_SHA256 = classHash(ProductStudioEngine.class);
  private static final String SERVICE_SHA256 = classHash(ProductStudioService.class);

  private ProductStudioCustomerDiagnostics() {}

  static IllegalStateException failure(ProductMaster product, Process process, String stage,
      boolean preview, RuntimeException cause) {
    String reference = UUID.randomUUID().toString();
    LOG.error("PM_CUSTOMER_PROCESS_FAILURE reference={} productId={} rowVersion={} stage={} "
            + "mode={} source={} schemaVersion={} questionCount={} ruleCount={} "
            + "processSha256={} definitionSha256={} engineSha256={} serviceSha256={} route={} "
            + "exception={}",
        reference, product.getId(), product.getRowVersion(), stage,
        preview ? "PREVIEW" : "VERIFIED", product.getStudioProcessJson() == null ? "DEFAULT" : "SAVED",
        process == null ? null : process.schemaVersion(),
        process == null || process.questions() == null ? null : process.questions().size(),
        process == null || process.rules() == null ? null : process.rules().size(),
        hash(product.getStudioProcessJson()), hash(product.getStudioDefinitionJson()),
        ENGINE_SHA256, SERVICE_SHA256, route(), cause.getClass().getName(), safeTrace(cause));
    // Existing API handlers expose only this safe message. The original stays in the server log.
    return new IllegalStateException("현재 제품 옵션을 확인하는 중 문제가 발생했습니다. 잠시 후 다시 시도해 주세요. "
        + "계속되면 제품 문의 시 문의번호를 알려 주세요. (문의번호: " + reference + ")");
  }

  private static String route() {
    if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs))
      return "NON_HTTP";
    // Use the route template, never the raw URI/query which can include public access tokens.
    Object pattern = attrs.getRequest().getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    return attrs.getRequest().getMethod() + " " + (pattern == null ? "UNRESOLVED" : pattern);
  }

  private static String hash(String value) {
    if (value == null) return "NONE";
    return digest(value.getBytes(StandardCharsets.UTF_8));
  }

  private static String classHash(Class<?> type) {
    try (InputStream bytes = type.getResourceAsStream(type.getSimpleName() + ".class")) {
      return bytes == null ? "UNAVAILABLE" : digest(bytes.readAllBytes());
    } catch (Exception ignored) {
      return "UNAVAILABLE";
    }
  }

  private static String digest(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      return "UNAVAILABLE";
    }
  }

  private static Throwable safeTrace(Throwable cause) {
    // Jackson messages may contain excerpts of saved JSON. Keep the exception types and stack
    // locations, but exclude parser excerpts and nested exception messages from diagnostic output.
    String reason = cause instanceof IllegalArgumentException || cause instanceof IllegalStateException
        ? cause.getMessage() : null;
    Throwable safe = new Throwable(cause.getClass().getName() + ": "
        + (reason == null ? "see exception type and stack" : reason.replace('\n', ' ').replace('\r', ' ')));
    safe.setStackTrace(cause.getStackTrace());
    Throwable cursor = cause.getCause();
    Throwable tail = safe;
    for (int depth = 0; cursor != null && cursor != cause && depth < 8; depth++) {
      Throwable next = new Throwable(cursor.getClass().getName());
      next.setStackTrace(cursor.getStackTrace());
      tail.initCause(next);
      tail = next;
      cursor = cursor.getCause();
    }
    return safe;
  }
}
