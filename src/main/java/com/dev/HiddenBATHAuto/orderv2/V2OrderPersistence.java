package com.dev.HiddenBATHAuto.orderv2;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.orm.jpa.*;
import org.springframework.boot.orm.jpa.EntityManagerFactoryBuilder;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@EnableJpaRepositories(basePackages = {
        "com.dev.HiddenBATHAuto.orderv2.repository.catalog",
        "com.dev.HiddenBATHAuto.orderv2.repository.order",
        "com.dev.HiddenBATHAuto.orderv2.repository.notification",
        "com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.repository"
}, entityManagerFactoryRef = "v2Emf", transactionManagerRef = "v2Tx")
public class V2OrderPersistence {
    @Bean
    LocalContainerEntityManagerFactoryBean v2Emf(EntityManagerFactoryBuilder builder,V2Storage storage) {
        return builder.dataSource(storage.source).packages("com.dev.HiddenBATHAuto.orderv2.model")
            .persistenceUnit("orderV2").properties(java.util.Map.of(
                "hibernate.hbm2ddl.auto","none",
                "hibernate.cache.use_second_level_cache","false",
                "hibernate.cache.use_query_cache","false",
                "hibernate.session_factory.statement_inspector",new V2Tables.Isolation(),
                "hibernate.metadata_builder_contributor",new V2Functions(),
                "hibernate.physical_naming_strategy",org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy.class.getName(),
                "hibernate.implicit_naming_strategy",org.springframework.boot.orm.jpa.hibernate.SpringImplicitNamingStrategy.class.getName()
            )).build();
    }
    @Bean
    JpaTransactionManager v2Tx(@Qualifier("v2Emf") jakarta.persistence.EntityManagerFactory factory){
        return new JpaTransactionManager(factory);
    }
    @Bean
    org.springframework.boot.web.servlet.FilterRegistrationBean<org.springframework.orm.jpa.support.OpenEntityManagerInViewFilter> v2View(){
        var f=new org.springframework.orm.jpa.support.OpenEntityManagerInViewFilter();
        f.setEntityManagerFactoryBeanName("v2Emf");
        var registration=new org.springframework.boot.web.servlet.FilterRegistrationBean<>(f);
        registration.addUrlPatterns("/management/v2/*","/admin/v2/*","/api/internal/v2/*","/team/v2/*","/customer/v2/*","/api/team/v2/*");
        return registration;
    }
}
