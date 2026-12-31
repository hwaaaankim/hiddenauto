package com.dev.HiddenBATHAuto.orderv2;

import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2MenuTemplates {
    // Thymeleaf will use its ordinary resolver for every other view and when V2 is off.
    @Bean
    SpringResourceTemplateResolver v2MenuResolver(V2Storage verifiedDev) {
        var resolver=new SpringResourceTemplateResolver();
        resolver.setOrder(-100);
        resolver.setPrefix("classpath:/templates/order-v2-menus/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        resolver.setTemplateMode("HTML");
        resolver.setCheckExistence(true);
        resolver.setResolvablePatterns(Set.of("fragments/administration/common","fragments/front/common",
                "fragments/administration/common.html","fragments/front/common.html"));
        return resolver;
    }
}
