package com.dev.HiddenBATHAuto.orderv2.service.ordernotification;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationPolicyRowDto;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationAction;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationRecipientGroup;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderChangeSourceArea;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.notification.OrderNotificationPolicy;
import com.dev.HiddenBATHAuto.orderv2.repository.notification.V2OrderNotificationPolicyRepository;

import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
public class V2OrderNotificationPolicyService {

    private final V2OrderNotificationPolicyRepository policyRepository;
    private final V2OrderNotificationPolicyCatalog catalog;

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public Map<OrderNotificationRecipientGroup, ChannelPolicy> resolvePolicies(
            OrderChangeSourceArea sourceArea,
            OrderNotificationAction action
    ) {
        OrderChangeSourceArea safeSource = sourceArea == null ? OrderChangeSourceArea.SYSTEM : sourceArea;
        OrderNotificationAction safeAction = action == null ? OrderNotificationAction.UPDATE : action;

        Map<OrderNotificationRecipientGroup, OrderNotificationPolicy> stored = policyRepository
                .findBySourceAreaAndAction(safeSource, safeAction)
                .stream()
                .collect(Collectors.toMap(
                        OrderNotificationPolicy::getRecipientGroup,
                        row -> row,
                        (left, right) -> left,
                        () -> new EnumMap<>(OrderNotificationRecipientGroup.class)
                ));

        // 전용 정책을 처음 저장하기 전에는 기존 발주 수정의 수신그룹별 선택을 이어받습니다.
        if (safeAction == OrderNotificationAction.COMPANY_TRANSFER && safeSource == OrderChangeSourceArea.MANAGEMENT) {
            for (OrderNotificationPolicy previous : policyRepository.findBySourceAreaAndAction(safeSource, OrderNotificationAction.UPDATE)) {
                stored.putIfAbsent(previous.getRecipientGroup(), previous);
            }
        }

        Map<OrderNotificationRecipientGroup, ChannelPolicy> result =
                new EnumMap<>(OrderNotificationRecipientGroup.class);
        for (OrderNotificationRecipientGroup group : OrderNotificationRecipientGroup.values()) {
            OrderNotificationPolicy row = stored.get(group);
            if (row != null) {
                result.put(group, new ChannelPolicy(
                        row.isWebEnabled(),
                        row.isKakaoEnabled(),
                        row.isImportantEnabled()
                ));
                continue;
            }

            V2OrderNotificationPolicyCatalog.Definition definition = catalog.find(safeSource, safeAction, group);
            if (definition != null) {
                result.put(group, new ChannelPolicy(
                        definition.defaultWebEnabled(),
                        definition.defaultKakaoEnabled(),
                        definition.defaultImportantEnabled()
                ));
            } else {
                // 아직 관리화면 카탈로그에 추가되지 않은 신규 operation도 기존 발송 흐름을 보존합니다.
                result.put(group, new ChannelPolicy(true, true, false));
            }
        }
        return result;
    }

    public ChannelPolicy defaultPolicy(
            OrderChangeSourceArea sourceArea,
            OrderNotificationAction action,
            OrderNotificationRecipientGroup recipientGroup
    ) {
        OrderChangeSourceArea safeSource = sourceArea == null ? OrderChangeSourceArea.SYSTEM : sourceArea;
        OrderNotificationAction safeAction = action == null ? OrderNotificationAction.UPDATE : action;
        OrderNotificationRecipientGroup safeGroup = recipientGroup == null
                ? OrderNotificationRecipientGroup.MANAGEMENT
                : recipientGroup;
        V2OrderNotificationPolicyCatalog.Definition definition = catalog.find(safeSource, safeAction, safeGroup);
        return definition == null
                ? new ChannelPolicy(true, true, false)
                : new ChannelPolicy(
                        definition.defaultWebEnabled(),
                        definition.defaultKakaoEnabled(),
                        definition.defaultImportantEnabled()
                );
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public Map<String, List<OrderNotificationPolicyRowDto>> getPolicySections() {
        Map<String, OrderNotificationPolicy> storedByKey = policyRepository.findAll().stream()
                .collect(Collectors.toMap(
                        row -> key(row.getSourceArea(), row.getAction(), row.getRecipientGroup()),
                        row -> row,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));

        Map<String, List<OrderNotificationPolicyRowDto>> sections = new LinkedHashMap<>();
        for (V2OrderNotificationPolicyCatalog.Definition definition : catalog.getDefinitions()) {
            String key = definition.key();
            OrderNotificationPolicy stored = storedByKey.get(key);
            if (stored == null && definition.action() == OrderNotificationAction.COMPANY_TRANSFER
                    && definition.sourceArea() == OrderChangeSourceArea.MANAGEMENT) {
                stored = storedByKey.get(key(definition.sourceArea(), OrderNotificationAction.UPDATE, definition.recipientGroup()));
            }
            boolean webEnabled = stored != null
                    ? stored.isWebEnabled()
                    : definition.defaultWebEnabled();
            boolean kakaoEnabled = stored != null
                    ? stored.isKakaoEnabled()
                    : definition.defaultKakaoEnabled();
            boolean importantEnabled = stored != null
                    ? stored.isImportantEnabled()
                    : definition.defaultImportantEnabled();

            OrderNotificationPolicyRowDto dto = OrderNotificationPolicyRowDto.builder()
                    .key(key)
                    .sourceArea(definition.sourceArea().name())
                    .sourceAreaLabel(definition.sourceArea().getLabel())
                    .action(definition.action().name())
                    .actionLabel(definition.action().getLabel())
                    .recipientGroup(definition.recipientGroup().name())
                    .recipientGroupLabel(definition.recipientGroup().getLabel())
                    .description(definition.description())
                    .webEnabled(webEnabled)
                    .kakaoEnabled(kakaoEnabled)
                    .importantEnabled(importantEnabled)
                    .configurable(definition.configurable())
                    .build();

            sections.computeIfAbsent(definition.sourceArea().getLabel(), ignored -> new ArrayList<>()).add(dto);
        }
        sections.replaceAll((label, rows) -> List.copyOf(rows));
        return sections;
    }

    @Transactional("v2Tx")
    public void saveAll(
            Set<String> webKeys,
            Set<String> kakaoKeys,
            Set<String> importantKeys,
            Member actor
    ) {
        Set<String> normalizedWebKeys = normalizeKeys(webKeys);
        Set<String> normalizedKakaoKeys = normalizeKeys(kakaoKeys);
        Set<String> normalizedImportantKeys = normalizeKeys(importantKeys);
        Map<String, OrderNotificationPolicy> existing = policyRepository.findAll().stream()
                .collect(Collectors.toMap(
                        row -> key(row.getSourceArea(), row.getAction(), row.getRecipientGroup()),
                        row -> row,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));

        Long actorId = actor != null ? actor.getId() : null;
        String actorUsername = actor != null ? actor.getUsername() : null;
        List<OrderNotificationPolicy> saves = new ArrayList<>();

        for (V2OrderNotificationPolicyCatalog.Definition definition : catalog.getDefinitions()) {
            if (!definition.configurable()) continue;

            String key = definition.key();
            boolean webEnabled = normalizedWebKeys.contains(key);
            boolean kakaoEnabled = normalizedKakaoKeys.contains(key);
            boolean importantEnabled = normalizedImportantKeys.contains(key);
            OrderNotificationPolicy row = existing.get(key);
            if (row == null) {
                row = OrderNotificationPolicy.create(
                        definition.sourceArea(),
                        definition.action(),
                        definition.recipientGroup(),
                        webEnabled,
                        kakaoEnabled,
                        importantEnabled,
                        actorId,
                        actorUsername
                );
            } else {
                row.update(webEnabled, kakaoEnabled, importantEnabled, actorId, actorUsername);
            }
            saves.add(row);
        }

        policyRepository.saveAll(saves);
        policyRepository.flush();
    }

    private Set<String> normalizeKeys(Set<String> keys) {
        if (keys == null || keys.isEmpty()) return Set.of();
        return keys.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String key(
            OrderChangeSourceArea sourceArea,
            OrderNotificationAction action,
            OrderNotificationRecipientGroup recipientGroup
    ) {
        return sourceArea.name() + "|" + action.name() + "|" + recipientGroup.name();
    }

    public record ChannelPolicy(boolean webEnabled, boolean kakaoEnabled, boolean importantEnabled) {
        public ChannelPolicy withAlsoEnabled(ChannelPolicy other) {
            return new ChannelPolicy(webEnabled || other.webEnabled, kakaoEnabled || other.kakaoEnabled,
                    importantEnabled || other.importantEnabled);
        }

        public boolean disabled() {
            return !webEnabled && !kakaoEnabled && !importantEnabled;
        }
    }
}
