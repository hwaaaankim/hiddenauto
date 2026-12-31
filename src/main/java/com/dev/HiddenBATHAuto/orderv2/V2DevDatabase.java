package com.dev.HiddenBATHAuto.orderv2;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

// Evaluate without opening a connection, resolving credentials or loading V2 repositories.
// V2Storage verifies DATABASE() on both pools independently before any business operation.
public final class V2DevDatabase implements Condition {
    @Override
    public boolean matches(ConditionContext ctx, AnnotatedTypeMetadata metadata) {
        var env = ctx.getEnvironment();
        if (!"true".equalsIgnoreCase(env.getProperty("hiddenauto.order-v2.enabled"))) return false;
        String url = env.getProperty("spring.datasource.hikari.jdbc-url");
        if (url == null || url.isBlank()) url = env.getProperty("spring.datasource.url", "");
        return url.matches("^jdbc:mariadb://[^/?#]+/hiddenauto_dev(?:[?][^#]*)?$");
    }
}
