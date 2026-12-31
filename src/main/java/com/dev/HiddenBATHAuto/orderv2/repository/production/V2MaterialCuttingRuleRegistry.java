package com.dev.HiddenBATHAuto.orderv2.repository.production;

import java.util.List;

import org.springframework.stereotype.Component;

import com.dev.HiddenBATHAuto.orderv2.dto.production.MaterialCuttingDtos.MaterialCuttingParsedOptionsDto;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.service.production.V2MaterialCuttingRule;

import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Component
@RequiredArgsConstructor
public class V2MaterialCuttingRuleRegistry {

    private final List<V2MaterialCuttingRule> rules;

    public V2MaterialCuttingRule resolve(Order order, MaterialCuttingParsedOptionsDto options) {
        return rules.stream()
                .filter(rule -> rule.supports(order, options))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("적용 가능한 자재재단 공식이 없습니다."));
    }

    public boolean canResolve(Order order, MaterialCuttingParsedOptionsDto options) {
        return rules.stream().anyMatch(rule -> rule.supports(order, options));
    }
}
