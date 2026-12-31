package com.dev.HiddenBATHAuto.orderv2.service.ordernotification;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dev.HiddenBATHAuto.config.notification.OrderNotificationProperties;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderImportantNotificationBatchDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationFieldDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationItemDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationPageDto;
import com.dev.HiddenBATHAuto.orderv2.dto.ordernotification.OrderNotificationSummaryDto;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationAction;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationAudience;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationCategory;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationRecipientGroup;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderChangeSourceArea;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderWorkArea;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.auth.MemberRole;
import com.dev.HiddenBATHAuto.orderv2.model.notification.OrderNotification;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.orderv2.model.task.audit.OrderChangeEvent;
import com.dev.HiddenBATHAuto.orderv2.model.task.audit.OrderChangeField;
import com.dev.HiddenBATHAuto.orderv2.repository.notification.V2OrderNotificationRepository;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderTeamAccessPolicyService;
import com.dev.HiddenBATHAuto.orderv2.service.ordernotification.V2OrderNotificationPolicyService.ChannelPolicy;

import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
public class V2OrderNotificationService {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_IMPORTANT_POPUP_SIZE = 100;
    private static final int READ_BATCH_SIZE = 500;

    private final V2OrderNotificationRepository notificationRepository;
    private final V2OrderNotificationRecipientResolver recipientResolver;
    private final V2OrderNotificationActionResolver actionResolver;
    private final V2OrderNotificationPolicyService policyService;
    private final V2OrderTeamAccessPolicyService accessPolicyService;
    private final OrderNotificationProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final V2OrderNotificationBatchContext batchContext;

    @Transactional("v2Tx")
    public List<OrderNotification> createForChangeEvent(
            OrderChangeEvent event,
            OrderNotificationAudience audience,
            Set<OrderWorkArea> affectedAreas,
            String explicitTitle,
            String explicitMessage,
            Collection<Long> additionalRecipientMemberIds
    ) {
        if (!properties.isEnabled() || event == null || event.getOrder() == null) {
            return List.of();
        }

        List<V2OrderNotificationRecipientResolver.RecipientTarget> targets = recipientResolver.resolve(
                event,
                affectedAreas,
                audience,
                additionalRecipientMemberIds
        );
        if (targets.isEmpty()) {
            return List.of();
        }

        OrderNotificationAction action = actionResolver.resolve(event);
        Map<OrderNotificationRecipientGroup, ChannelPolicy> policies = policyService.resolvePolicies(event.getSourceArea(), action);
        if (action == OrderNotificationAction.COMPANY_TRANSFER) {
            OrderNotificationAction statusAction = actionResolver.resolveStatusAction(event);
            if (statusAction != null) {
                // 한 저장에서 가시성도 바뀌면 기존 상태 알림을 지키면서 수신자별 한 행으로 저장합니다.
                policyService.resolvePolicies(event.getSourceArea(), statusAction)
                        .forEach((group, channels) -> policies.merge(group, channels, ChannelPolicy::withAlsoEnabled));
            }
        }

        String defaultTitle = normalizeText(explicitTitle) != null
                ? explicitTitle.trim()
                : defaultTitle(event, audience);
        String defaultMessage = normalizeText(explicitMessage) != null
                ? explicitMessage.trim()
                : defaultMessage(event, action);
        String kakaoBatchKey = batchContext.currentBatchKey();

        List<OrderNotification> notifications = new ArrayList<>(targets.size());
        for (V2OrderNotificationRecipientResolver.RecipientTarget target : targets) {
            ChannelPolicy channelPolicy = policies.getOrDefault(
                    target.recipientGroup(),
                    policyService.defaultPolicy(event.getSourceArea(), action, target.recipientGroup())
            );
            if (channelPolicy.disabled()) {
                continue;
            }

            String recipientMessage = firstNonBlank(target.message(), defaultMessage);
            if (action == OrderNotificationAction.COMPANY_TRANSFER && normalizeText(target.message()) != null) {
                // 상태 전환·담당 해제 안내와 업체 변경을 함께 저장한 경우 두 사유를 모두 전달합니다.
                recipientMessage = defaultMessage + " " + target.message().trim();
            }
            notifications.add(OrderNotification.create(
                    event,
                    target.member(),
                    target.category(),
                    action,
                    target.recipientGroup(),
                    channelPolicy.webEnabled(),
                    channelPolicy.kakaoEnabled(),
                    channelPolicy.importantEnabled(),
                    firstNonBlank(target.title(), defaultTitle),
                    recipientMessage,
                    kakaoBatchKey
            ));
        }
        if (notifications.isEmpty()) return List.of();

        List<OrderNotification> saved = notificationRepository.saveAll(notifications);
        notificationRepository.flush();

        List<Long> ids = saved.stream()
                .map(OrderNotification::getId)
                .filter(Objects::nonNull)
                .toList();
        if (!ids.isEmpty()) {
            eventPublisher.publishEvent(new V2OrderNotificationsCreatedEvent(ids));
        }
        return saved;
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public OrderNotificationSummaryDto getSummary(Member member) {
        Long memberId = requireMemberId(member);
        Map<String, Long> counts = new LinkedHashMap<>();
        for (OrderNotificationCategory category : OrderNotificationCategory.values()) {
            counts.put(category.name(), 0L);
        }

        for (Object[] row : notificationRepository.countUnreadByCategory(memberId)) {
            if (row == null || row.length < 2 || !(row[0] instanceof OrderNotificationCategory category)) {
                continue;
            }
            long count = row[1] instanceof Number number ? number.longValue() : 0L;
            counts.put(category.name(), count);
        }

        return OrderNotificationSummaryDto.builder()
                .totalUnreadCount(notificationRepository.countBellUnread(memberId))
                .importantUnreadCount(notificationRepository.countImportantUnread(memberId))
                .pendingImportantConfirmationCount(notificationRepository.countPendingImportantConfirmation(memberId))
                .unreadCountByCategory(counts)
                .build();
    }

    /**
     * 읽지 않은 종 알림을 ID 커서 방식으로 조회합니다. 중요알림 탭은 importantOnly로 분리하며, 새 알림이 동시에 들어와도 다음 페이지가 중복/누락되지 않습니다.
     */
    @Transactional(transactionManager="v2Tx", readOnly = true)
    public OrderNotificationPageDto getNotifications(
            Member member,
            OrderNotificationCategory category,
            boolean importantOnly,
            Long cursor,
            int size
    ) {
        Long memberId = requireMemberId(member);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));
        List<Long> fetchedIds = importantOnly
                ? notificationRepository.findUnreadImportantIds(
                        memberId,
                        cursor,
                        PageRequest.of(0, safeSize + 1)
                )
                : notificationRepository.findUnreadIds(
                        memberId,
                        category,
                        cursor,
                        PageRequest.of(0, safeSize + 1)
                );

        boolean hasNext = fetchedIds.size() > safeSize;
        List<Long> pageIds = hasNext
                ? new ArrayList<>(fetchedIds.subList(0, safeSize))
                : new ArrayList<>(fetchedIds);
        Long nextCursor = hasNext && !pageIds.isEmpty()
                ? pageIds.get(pageIds.size() - 1)
                : null;

        List<OrderNotification> pageRows = loadDetailsInOrder(pageIds);

        return OrderNotificationPageDto.builder()
                .content(pageRows.stream().map(this::toDto).toList())
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .size(safeSize)
                .build();
    }

    /**
     * 강제 중요알림 팝업에서 아직 확인하지 않은 알림을 조회합니다.
     * 종 알림 readAt과는 무관하며, 한 번에 최대 100건씩 확인하도록 제한합니다.
     */
    @Transactional(transactionManager="v2Tx", readOnly = true)
    public OrderImportantNotificationBatchDto getPendingImportantNotifications(Member member, int size) {
        Long memberId = requireMemberId(member);
        int safeSize = Math.min(MAX_IMPORTANT_POPUP_SIZE, Math.max(1, size));
        long totalPendingCount = notificationRepository.countPendingImportantConfirmation(memberId);
        List<Long> ids = totalPendingCount <= 0
                ? List.of()
                : notificationRepository.findPendingImportantIds(memberId, PageRequest.of(0, safeSize));
        List<OrderNotification> rows = loadDetailsInOrder(ids);

        return OrderImportantNotificationBatchDto.builder()
                .content(rows.stream().map(this::toDto).toList())
                .totalPendingCount(totalPendingCount)
                .hasMore(totalPendingCount > rows.size())
                .size(safeSize)
                .build();
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public Set<Long> getPendingViewerChangeOrderIds(Collection<Long> orderIds, Member member) {
        if (member == null || member.getId() == null || orderIds == null || orderIds.isEmpty()) return Set.of();
        return notificationRepository.findPendingViewerChangeOrderIds(orderIds, member.getId(),
                member.getUsername() == null ? "" : member.getUsername(),
                List.of(OrderNotificationAction.REGISTER, OrderNotificationAction.NORMAL_REGISTER,
                        OrderNotificationAction.URGENT_REGISTER, OrderNotificationAction.CHECK_CONFIRM));
    }

    /** 개별 읽음 처리는 종 알림 또는 중요알림으로 노출 가능한 행에 반영합니다. */
    @Transactional("v2Tx")
    public OrderNotificationItemDto markRead(Member member, Long notificationId) {
        Long memberId = requireMemberId(member);
        if (notificationId == null) {
            throw new IllegalArgumentException("알림 ID가 없습니다.");
        }

        OrderNotification notification = notificationRepository
                .findReadableByIdAndRecipient(notificationId, memberId)
                .orElseThrow(() -> new IllegalArgumentException("해당 알림을 찾을 수 없습니다."));
        notification.markRead(LocalDateTime.now());
        return toDto(notification);
    }

    /**
     * 일괄확인은 현재 브라우저에 실제로 로드된 ID만 처리합니다. 다른 사용자의 ID는 recipient 조건으로 무시됩니다.
     */
    @Transactional("v2Tx")
    public int markLoadedRead(Member member, Collection<Long> notificationIds) {
        Long memberId = requireMemberId(member);
        LinkedHashSet<Long> ids = normalizeIds(notificationIds);
        if (ids.isEmpty()) return 0;

        int updated = 0;
        List<Long> list = new ArrayList<>(ids);
        for (int start = 0; start < list.size(); start += READ_BATCH_SIZE) {
            int end = Math.min(start + READ_BATCH_SIZE, list.size());
            updated += notificationRepository.markReadByIds(memberId, list.subList(start, end));
        }
        return updated;
    }

    /**
     * 강제 중요알림 팝업의 확인 처리입니다. readAt은 변경하지 않으므로 종 알림의 중요알림 탭에는 그대로 남습니다.
     */
    @Transactional("v2Tx")
    public int confirmImportant(Member member, Collection<Long> notificationIds) {
        Long memberId = requireMemberId(member);
        LinkedHashSet<Long> ids = normalizeIds(notificationIds);
        if (ids.isEmpty()) return 0;

        int updated = 0;
        List<Long> list = new ArrayList<>(ids);
        for (int start = 0; start < list.size(); start += READ_BATCH_SIZE) {
            int end = Math.min(start + READ_BATCH_SIZE, list.size());
            updated += notificationRepository.markImportantConfirmedByIds(memberId, list.subList(start, end));
        }
        return updated;
    }

    public OrderNotificationItemDto toDto(OrderNotification notification) {
        OrderChangeEvent event = notification.getEvent();
        OrderStatus resolvedStatus = notification.resolveOrderStatus();
        boolean registrationEvent = event != null
                && normalizeText(event.getOperationCode()) != null
                && event.getOperationCode().toUpperCase(Locale.ROOT).contains("ORDER_CREATED");
        List<OrderNotificationFieldDto> changes = !registrationEvent && event != null && event.getFields() != null
                ? event.getFields().stream()
                        .sorted(Comparator.comparingInt(OrderChangeField::getSortOrder))
                        .map(field -> OrderNotificationFieldDto.builder()
                                .fieldKey(field.getFieldKey())
                                .fieldLabel(field.getFieldLabel())
                                .beforeValue(field.getBeforeValue())
                                .afterValue(field.getAfterValue())
                                .build())
                        .toList()
                : List.of();

        Shortcut shortcut = resolveShortcut(notification);
        return OrderNotificationItemDto.builder()
                .id(notification.getId())
                .eventId(event != null ? event.getId() : null)
                .orderId(notification.resolveOrderId())
                .orderStatus(resolvedStatus != null ? resolvedStatus.name() : null)
                .orderStatusLabel(resolvedStatus != null ? resolvedStatus.getLabel() : null)
                .taskId(notification.resolveTaskId())
                .category(notification.getCategory().name())
                .categoryLabel(notification.getCategory().getLabel())
                .title(notification.getTitle())
                .message(notification.getMessage())
                .sourceArea(event != null && event.getSourceArea() != null ? event.getSourceArea().name() : null)
                .sourceAreaLabel(event != null && event.getSourceArea() != null ? event.getSourceArea().getLabel() : null)
                .actorMemberId(event != null ? event.getActorMemberId() : null)
                .actorUsername(event != null ? event.getActorUsername() : null)
                .actorDisplayName(event != null ? event.getActorDisplayName() : null)
                .operationCode(event != null ? event.getOperationCode() : null)
                .operationLabel(event != null ? event.getOperationLabel() : null)
                .summary(event != null ? event.getSummary() : null)
                .webEnabled(notification.isWebEnabled())
                .important(notification.isImportantEnabled())
                .importantConfirmed(notification.getImportantConfirmedAt() != null)
                .importantConfirmedAt(notification.getImportantConfirmedAt())
                .read(notification.getReadAt() != null)
                .readAt(notification.getReadAt())
                .createdAt(notification.getCreatedAt())
                .createdAtText(notification.getCreatedAt() != null
                        ? notification.getCreatedAt().format(DATE_TIME_FORMATTER)
                        : "")
                .changes(changes)
                .shortcutEnabled(shortcut.enabled())
                .shortcutLabel(shortcut.label())
                .shortcutUrl(shortcut.url())
                .build();
    }

    private Shortcut resolveShortcut(OrderNotification notification) {
        Order order = notification.getOrder();
        OrderChangeEvent event = notification.getEvent();
        Member recipient = notification.getRecipient();

        /*
         * 오더가 삭제되었거나 FK가 해제된 감사 이력은 ID 스냅샷만 표시하고 링크는 제공하지 않습니다.
         * 담당자 변경 후 이전 담당자처럼 현재 조회 권한을 잃은 수신자도 아래 권한 검사에서 링크가 제거됩니다.
         */
        if (order == null || order.getId() == null || recipient == null) return Shortcut.disabled();

        long orderId = order.getId();
        String status = order.getStatus() != null ? order.getStatus().name() : "all";
        MemberRole role = recipient.getRole();
        if (role == MemberRole.ADMIN || isManagementTeamManager(recipient)) {
            // ADMIN 또는 관리팀 MANAGEMENT만 관리 발주 페이지 바로가기를 사용합니다.
            // 타 팀 MANAGEMENT는 아래 팀별 접근 정책으로 내려가 기존 팀원과 동일한 경로를 사용합니다.
            return new Shortcut(true, "발주 바로가기",
                    "/management/v2/nonStandardTaskList?orderIdFrom=" + orderId
                            + "&orderIdTo=" + orderId
                            + "&orderStatus=" + encode(status)
                            + "&dateCriteria=all&productCategoryId=all&standard=all&size=10");
        }

        OrderStatus transitionAfter = resolveStatusAfter(event);
        if (isHidden(order.getStatus()) || isHidden(transitionAfter)) {
            return Shortcut.disabled();
        }

        String teamName = recipient.getTeam() != null ? normalizeText(recipient.getTeam().getName()) : null;
        if ("생산팀".equals(teamName)) {
            if (!accessPolicyService.canViewProductionOrder(recipient, order)) {
                return Shortcut.disabled();
            }
            return new Shortcut(true, "생산 발주 바로가기",
                    "/team/v2/productionList?orderIdFrom=" + orderId
                            + "&orderIdTo=" + orderId
                            + "&statusFilter=" + encode(status));
        }
        if ("배송팀".equals(teamName)) {
            if (!accessPolicyService.canViewDeliveryOrder(recipient, order)) {
                return Shortcut.disabled();
            }
            StringBuilder url = new StringBuilder("/team/v2/deliveryRoute?orderIdFrom=")
                    .append(orderId).append("&orderIdTo=").append(orderId);
            if (order.getPreferredDeliveryDate() != null) {
                url.append("&deliveryDate=").append(order.getPreferredDeliveryDate().toLocalDate());
            }
            return new Shortcut(true, "배송 발주 바로가기", url.toString());
        }
        if ("출고팀".equals(teamName)) {
            if (!accessPolicyService.canViewDispatchOrder(recipient, order)) {
                return Shortcut.disabled();
            }
            return new Shortcut(true, "출고 발주 바로가기",
                    "/team/v2/dispatchList?orderIdFrom=" + orderId + "&orderIdTo=" + orderId);
        }
        return Shortcut.disabled();
    }

    private boolean isManagementTeamManager(Member member) {
        return member != null
                && member.getRole() == MemberRole.MANAGEMENT
                && member.getTeam() != null
                && "관리팀".equals(normalizeText(member.getTeam().getName()));
    }

    private OrderStatus resolveStatusAfter(OrderChangeEvent event) {
        if (event == null || event.getFields() == null) return null;
        for (OrderChangeField field : event.getFields()) {
            if (field == null || !"status".equalsIgnoreCase(normalizeText(field.getFieldKey()))) continue;
            String value = normalizeText(field.getAfterValue());
            if (value == null) return null;
            for (OrderStatus status : OrderStatus.values()) {
                if (status.name().equalsIgnoreCase(value) || status.getLabel().equals(value)) return status;
            }
        }
        return null;
    }

    private boolean isHidden(OrderStatus status) {
        return status == OrderStatus.REQUESTED || status == OrderStatus.CANCELED;
    }

    private String defaultTitle(OrderChangeEvent event, OrderNotificationAudience audience) {
        Long orderId = event.resolveOrderId();
        if (audience == OrderNotificationAudience.MANAGED_BY_ONLY) {
            return "긴급 관리자요청 · 발주 #" + orderId;
        }

        String operationCode = normalizeText(event.getOperationCode());
        String upperCode = operationCode != null ? operationCode.toUpperCase(Locale.ROOT) : "";
        if (upperCode.contains("URGENT_REGISTER")) {
            return "긴급발주등록 · 발주 #" + orderId;
        }
        if (upperCode.contains("NORMAL_REGISTER")) {
            return "일반발주등록 · 발주 #" + orderId;
        }
        if (upperCode.contains("ORDER_CREATED")) {
            return event.getSourceArea() == OrderChangeSourceArea.CUSTOMER
                    ? "고객 발주등록"
                    : "관리자 발주등록";
        }
        return event.getOperationLabel() + " · 발주 #" + orderId;
    }

    private String defaultMessage(OrderChangeEvent event, OrderNotificationAction action) {
        String actor = normalizeText(event.getActorDisplayName());
        if (actor == null) actor = normalizeText(event.getActorUsername());
        if (actor == null) actor = "시스템";
        if (action == OrderNotificationAction.COMPANY_TRANSFER) {
            return actor + "님이 오더 #" + event.resolveOrderId() + "의 대리점을 변경했습니다. "
                    + describeCompanyTransfer(event) + describeRelatedChanges(event);
        }

        String operationCode = normalizeText(event.getOperationCode());
        String upperCode = operationCode != null ? operationCode.toUpperCase(Locale.ROOT) : "";
        if (upperCode.contains("ORDER_CREATED")) {
            String registrationType;
            if (upperCode.contains("URGENT_REGISTER")) registrationType = "긴급발주등록";
            else if (upperCode.contains("NORMAL_REGISTER")) registrationType = "일반발주등록";
            else registrationType = event.getSourceArea() == OrderChangeSourceArea.CUSTOMER
                    ? "고객 발주등록"
                    : "관리자 발주등록";
            return actor + "님이 " + registrationType + "을 완료했습니다.";
        }
        String summary = normalizeText(event.getSummary());
        return actor + "님이 " + event.getOperationLabel() + " 작업을 처리했습니다."
                + (summary == null ? "" : " " + summary);
    }

    static String describeCompanyTransfer(OrderChangeEvent event) {
        if (event == null || event.getFields() == null) return "";
        for (OrderChangeField field : event.getFields()) {
            if (field != null && "requesterCompany".equals(field.getFieldKey())) {
                return field.getBeforeValue() + " → " + field.getAfterValue();
            }
        }
        return "";
    }

    static String describeRelatedChanges(OrderChangeEvent event) {
        if (event == null || event.getFields() == null) return "";
        StringBuilder details = new StringBuilder();
        for (OrderChangeField field : event.getFields()) {
            if (field == null) continue;
            if ("status".equals(field.getFieldKey()) || "assignedDeliveryHandler".equals(field.getFieldKey())) {
                details.append(". ").append(field.getFieldLabel()).append(" ")
                        .append(field.getBeforeValue()).append(" → ").append(field.getAfterValue());
            }
        }
        return details.toString();
    }

    private List<OrderNotification> loadDetailsInOrder(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        Map<Long, OrderNotification> notificationById = notificationRepository.findPageDetailsByIdIn(ids).stream()
                .filter(row -> row != null && row.getId() != null)
                .collect(java.util.stream.Collectors.toMap(
                        OrderNotification::getId,
                        row -> row,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
        return ids.stream()
                .map(notificationById::get)
                .filter(Objects::nonNull)
                .toList();
    }

    private LinkedHashSet<Long> normalizeIds(Collection<Long> notificationIds) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        if (notificationIds != null) {
            notificationIds.stream()
                    .filter(Objects::nonNull)
                    .filter(id -> id > 0)
                    .forEach(ids::add);
        }
        return ids;
    }

    private Long requireMemberId(Member member) {
        if (member == null || member.getId() == null) {
            throw new IllegalArgumentException("로그인 사용자 정보가 없습니다.");
        }
        return member.getId();
    }

    private String firstNonBlank(String preferred, String fallback) {
        return normalizeText(preferred) != null ? preferred.trim() : fallback;
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private String normalizeText(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record Shortcut(boolean enabled, String label, String url) {
        static Shortcut disabled() {
            return new Shortcut(false, null, null);
        }
    }
}
