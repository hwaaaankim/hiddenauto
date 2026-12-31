package com.dev.HiddenBATHAuto.orderv2.service.order;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2DeliveryOrderIndexRepository;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderImage;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderImageRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;

import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
public class V2OrderService {
    private final com.dev.HiddenBATHAuto.orderv2.V2Billing billing;

    private static final String DELIVERY_IMAGE_TYPE = "DELIVERY";

    private final V2DeliveryOrderIndexRepository deliveryImageIndexRepository;
    private final V2OrderRepository orderRepository;
    private final V2OrderImageRepository orderImageRepository;

    @Value("${spring.upload.path}")
    private String baseUploadPath;

    /**
     * 단건 배송완료 처리입니다.
     *
     * 기존 호출부 호환을 위해 시그니처는 유지합니다. 업로드된 MultipartFile은 즉시 byte[]로
     * 복사한 뒤 저장하므로 Servlet 임시파일이 이동되거나 소진되는 구현에 의존하지 않습니다.
     */
    @Transactional(transactionManager="v2Tx", rollbackFor = Exception.class)
    public void updateDeliveryStatusAndImages(
            Long orderId,
            String status,
            List<MultipartFile> files
    ) throws IOException {
        if (orderId == null) {
            throw new IllegalArgumentException("주문 ID가 없습니다.");
        }

        completeOrdersWithSharedImages(List.of(orderId), status, files);
    }

    /**
     * 동일 배송지 일괄완료용 메서드입니다.
     *
     * 중요한 처리 규칙:
     * 1. 사용자가 올린 MultipartFile은 각 파일당 한 번만 byte[]로 읽습니다.
     * 2. 같은 이미지 내용은 완료 대상 모든 주문에 각각 독립된 물리 파일로 저장합니다.
     * 3. 각 주문마다 독립된 OrderImage 행을 생성합니다.
     * 4. 따라서 한 주문의 이미지를 나중에 삭제해도 다른 주문의 증빙 파일이 같이 사라지지 않습니다.
     */
    @Transactional(transactionManager="v2Tx", rollbackFor = Exception.class)
    public void updateDeliveryStatusesAndSharedImages(
            List<Long> orderIds,
            String status,
            List<MultipartFile> files
    ) throws IOException {
        completeOrdersWithSharedImages(orderIds, status, files);
    }

    private void completeOrdersWithSharedImages(
            List<Long> orderIds,
            String status,
            List<MultipartFile> files
    ) throws IOException {
        OrderStatus requestedStatus = parseRequestedStatus(status);

        if (requestedStatus != OrderStatus.DELIVERY_DONE) {
            throw new IllegalStateException("배송팀은 배송완료 상태로만 변경할 수 있습니다.");
        }

        List<Long> distinctOrderIds = normalizeOrderIds(orderIds);
        List<Order> orders = loadOrdersInRequestedOrder(distinctOrderIds);

        // 파일 시스템에 손대기 전에 모든 주문 상태를 먼저 검증합니다.
        for (Order order : orders) {
            validateCurrentStatusForDeliveryDone(order);
            resolveRequesterMemberId(order);
        }

        List<DeliveryImagePayload> payloads = readImagePayloads(files);

        if (payloads.isEmpty()) {
            throw new IllegalStateException("배송완료 이미지가 1장 이상 필요합니다.");
        }

        List<Path> savedFilePaths = new ArrayList<>();
        List<OrderImage> imagesToSave = new ArrayList<>();
        LocalDateTime completedAt = LocalDateTime.now();

        try {
            for (Order order : orders) {
                for (DeliveryImagePayload payload : payloads) {
                    SavedDeliveryImage saved = saveIndependentImageFile(order, payload);
                    savedFilePaths.add(saved.path());
                    imagesToSave.add(toOrderImage(order, payload, saved, completedAt));
                }

                billing.complete(order,OrderStatus.DELIVERY_DONE);
                order.setStatus(OrderStatus.DELIVERY_DONE);
                order.setUpdatedAt(completedAt);
            }

            orderImageRepository.saveAll(imagesToSave);
            orderRepository.saveAll(orders);

            /*
             * 이 메서드가 더 큰 트랜잭션(예: 인덱스 재분류) 안에서 호출된 뒤 나중에 롤백되어도
             * 이미 생성한 파일이 남지 않도록 트랜잭션 종료 시점 정리를 등록합니다.
             */
            registerRollbackFileCleanup(savedFilePaths);

        } catch (IOException | RuntimeException e) {
            deleteSavedFilesQuietly(savedFilePaths);
            throw e;
        }
    }

    public record DeliveryImageView(Long id, String url, String filename) { }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public List<DeliveryImageView> getCompletedDeliveryImages(Member actor, Long orderId) {
        Order order = requireCompletedImageOrder(actor, orderId, false);
        return imageViews(order);
    }

    @Transactional(transactionManager="v2Tx", rollbackFor = Exception.class)
    public List<DeliveryImageView> replaceCompletedDeliveryImages(Member actor,
            Long orderId, List<Long> expectedIds, List<Long> keepIds, List<MultipartFile> files) throws IOException {
        Order order = requireCompletedImageOrder(actor, orderId, true);
        List<OrderImage> existing = order.getOrderImages().stream()
                .filter(i -> DELIVERY_IMAGE_TYPE.equalsIgnoreCase(i.getType())).toList();
        var current = existing.stream().map(OrderImage::getId).collect(Collectors.toSet());
        var expected = new HashSet<>(expectedIds == null ? List.<Long>of() : expectedIds);
        var keep = new HashSet<>(keepIds == null ? List.<Long>of() : keepIds);
        if (!current.equals(expected)) throw new IllegalStateException("이미지가 다른 화면에서 변경되었습니다. 다시 열어 확인해주세요.");
        if (!current.containsAll(keep)) throw new IllegalArgumentException("해당 주문에 없는 이미지입니다.");
        List<DeliveryImagePayload> payloads = readImagePayloads(files);
        if (keep.size() + payloads.size() < 1) throw new IllegalArgumentException("배송 증빙 이미지는 1장 이상 유지해야 합니다.");
        List<Path> paths = new ArrayList<>();
        try {
            List<OrderImage> added = new ArrayList<>();
            for (DeliveryImagePayload payload : payloads) {
                SavedDeliveryImage saved = saveIndependentImageFile(order, payload);
                paths.add(saved.path());
                added.add(toOrderImage(order, payload, saved, LocalDateTime.now()));
            }
            registerRollbackFileCleanup(paths);
            // 상태, 완료일(updatedAt), 배송순번은 변경하지 않습니다.
            // 과거 공유 파일 참조 보호를 위해 기존 물리 파일은 보존하고 이 주문의 연결만 제거합니다.
            order.getOrderImages().removeIf(i -> DELIVERY_IMAGE_TYPE.equalsIgnoreCase(i.getType()) && !keep.contains(i.getId()));
            order.getOrderImages().addAll(added);
            orderImageRepository.saveAll(added);
            orderImageRepository.flush();
            return imageViews(order);
        } catch (IOException | RuntimeException e) {
            deleteSavedFilesQuietly(paths);
            throw e;
        }
    }

    private Order requireCompletedImageOrder(Member actor, Long orderId, boolean lock) {
        if (actor == null || actor.getTeam() == null || !"배송팀".equals(actor.getTeam().getName()))
            throw new AccessDeniedException("배송팀만 접근할 수 있습니다.");
        var index = (lock ? deliveryImageIndexRepository.findByOrderIdForUpdate(orderId)
                : deliveryImageIndexRepository.findByOrder_Id(orderId))
                .orElseThrow(() -> new IllegalArgumentException("배송목록에 없는 주문입니다."));
        if (index.getDeliveryHandler() == null || !Objects.equals(index.getDeliveryHandler().getId(), actor.getId()))
            throw new AccessDeniedException("본인 담당 주문만 수정할 수 있습니다.");
        Order order = lock ? orderRepository.findByIdForChangeAuditLock(orderId).orElseThrow() : index.getOrder();
        if (order.getAssignedDeliveryHandler() != null && !Objects.equals(order.getAssignedDeliveryHandler().getId(), actor.getId()))
            throw new AccessDeniedException("배송 담당자가 변경되었습니다.");
        if (order.getStatus() != OrderStatus.DELIVERY_DONE)
            throw new IllegalArgumentException("배송완료 주문의 이미지만 수정할 수 있습니다.");
        return order;
    }

    private List<DeliveryImageView> imageViews(Order order) {
        return order.getOrderImages().stream().filter(i -> DELIVERY_IMAGE_TYPE.equalsIgnoreCase(i.getType()))
                .map(i -> new DeliveryImageView(i.getId(), i.getUrl(), i.getFilename())).toList();
    }

    private List<Long> normalizeOrderIds(List<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            throw new IllegalArgumentException("배송완료 처리할 주문이 없습니다.");
        }

        List<Long> distinct = orderIds.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new))
                .stream()
                .toList();

        if (distinct.isEmpty()) {
            throw new IllegalArgumentException("배송완료 처리할 주문이 없습니다.");
        }

        return distinct;
    }

    private List<Order> loadOrdersInRequestedOrder(List<Long> orderIds) {
        Map<Long, Order> orderMap = new LinkedHashMap<>();

        for (Order order : orderRepository.findAllById(orderIds)) {
            if (order == null || order.getId() == null) {
                continue;
            }

            orderMap.putIfAbsent(order.getId(), order);
        }

        List<Order> result = new ArrayList<>(orderIds.size());

        for (Long orderId : orderIds) {
            Order order = orderMap.get(orderId);

            if (order == null) {
                throw new IllegalArgumentException("해당 주문이 존재하지 않습니다. orderId=" + orderId);
            }

            result.add(order);
        }

        return result;
    }

    private List<DeliveryImagePayload> readImagePayloads(List<MultipartFile> files) throws IOException {
        List<MultipartFile> validFiles = filterValidImageFiles(files);
        List<DeliveryImagePayload> payloads = new ArrayList<>(validFiles.size());

        for (MultipartFile file : validFiles) {
            String originalFilename = resolveOriginalFilename(file);
            byte[] content = file.getBytes();

            if (content.length == 0) {
                continue;
            }

            String extension = detectWebImageExtension(content);
            if (extension == null) throw new IllegalArgumentException("웹에서 확인 가능한 이미지가 아닙니다. JPG 또는 PNG로 변환한 뒤 다시 선택해주세요: " + originalFilename);
            payloads.add(new DeliveryImagePayload(
                    originalFilename,
                    extension,
                    file.getContentType(),
                    content
            ));
        }

        return payloads;
    }

    private String detectWebImageExtension(byte[] bytes) {
        if (bytes.length < 12) return null;
        if ((bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255) return "jpg";
        if ((bytes[0] & 255) == 137 && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71
                && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10) return "png";
        String head = new String(bytes, 0, 12, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (head.startsWith("GIF87a") || head.startsWith("GIF89a")) return "gif";
        if (head.startsWith("RIFF") && head.substring(8).equals("WEBP")) return "webp";
        if (head.startsWith("BM")) return "bmp";
        return null;
    }

    private SavedDeliveryImage saveIndependentImageFile(
            Order order,
            DeliveryImagePayload payload
    ) throws IOException {
        Long requesterMemberId = resolveRequesterMemberId(order);
        String datePath = LocalDate.now().toString();
        String subPath = "order-v2/order/" + requesterMemberId + "/" + datePath + "/delivery";

        Path saveDir = Paths.get(baseUploadPath, subPath).normalize();
        com.dev.HiddenBATHAuto.orderv2.V2Files.check(baseUploadPath,saveDir);
        Files.createDirectories(saveDir);

        String storedName = UUID.randomUUID()
                + (StringUtils.hasText(payload.extension()) ? "." + payload.extension() : "");

        Path fullPath = saveDir.resolve(storedName).normalize();

        if (!fullPath.startsWith(saveDir)) {
            throw new IOException("배송완료 이미지 저장 경로가 올바르지 않습니다.");
        }

        Files.write(
                fullPath,
                payload.content(),
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
        );

        String url = "/upload/" + subPath.replace('\\', '/') + "/" + storedName;
        return new SavedDeliveryImage(fullPath, url);
    }

    private OrderImage toOrderImage(
            Order order,
            DeliveryImagePayload payload,
            SavedDeliveryImage saved,
            LocalDateTime uploadedAt
    ) {
        OrderImage image = new OrderImage();
        image.setType(DELIVERY_IMAGE_TYPE);
        image.setFilename(payload.originalFilename());
        image.setPath(saved.path().toString());
        image.setUrl(saved.url());
        image.setOrder(order);
        image.setUploadedAt(uploadedAt);
        return image;
    }

    private OrderStatus parseRequestedStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("변경할 배송 상태가 없습니다.");
        }

        try {
            return OrderStatus.valueOf(status.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("올바르지 않은 배송 상태입니다: " + status);
        }
    }

    private void validateCurrentStatusForDeliveryDone(Order order) {
        if (order == null) {
            throw new IllegalArgumentException("주문 정보가 없습니다.");
        }

        OrderStatus currentStatus = order.getStatus();

        if (currentStatus == null) {
            throw new IllegalStateException("현재 주문 상태를 확인할 수 없습니다.");
        }

        if (currentStatus == OrderStatus.CONFIRMED) {
            throw new IllegalStateException("승인 완료 상태에서는 배송완료 처리 및 증빙 업로드가 불가능합니다.");
        }

        if (currentStatus == OrderStatus.REQUESTED) {
            throw new IllegalStateException("고객 발주 상태에서는 배송완료 처리 및 증빙 업로드가 불가능합니다.");
        }

        if (currentStatus == OrderStatus.CANCELED) {
            throw new IllegalStateException("취소된 주문은 배송완료 처리할 수 없습니다.");
        }

        if (currentStatus == OrderStatus.DELIVERY_DONE) {
            throw new IllegalStateException("이미 배송완료 처리된 주문입니다.");
        }

        if (currentStatus != OrderStatus.PRODUCTION_DONE) {
            throw new IllegalStateException(
                    "생산완료 상태의 주문만 배송완료 처리할 수 있습니다. 현재 상태="
                            + currentStatus.getLabel()
            );
        }
    }

    private List<MultipartFile> filterValidImageFiles(List<MultipartFile> files) throws IOException {
        if (files == null || files.isEmpty()) {
            return List.of();
        }

        List<MultipartFile> validFiles = new ArrayList<>();

        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }

            if (isHeicImageFile(file)) {
                throw new IllegalArgumentException(
                        "HEIC/HEIF 배송완료 이미지는 화면에서 JPEG로 변환 후 업로드되어야 합니다. "
                                + "페이지를 새로고침한 뒤 이미지를 다시 선택해주세요."
                );
            }

            if (!isImageFile(file)) throw new IllegalArgumentException("이미지 파일만 업로드할 수 있습니다.");
            validFiles.add(file);
        }

        return validFiles;
    }

    private boolean isImageFile(MultipartFile file) {
        String contentType = file.getContentType();

        return contentType != null
                && contentType.toLowerCase(Locale.ROOT).startsWith("image/");
    }

    private boolean isHeicImageFile(MultipartFile file) throws IOException {
        if (file == null) {
            return false;
        }

        String contentType = file.getContentType();
        if (contentType != null) {
            String normalizedContentType = contentType.trim().toLowerCase(Locale.ROOT);
            if (normalizedContentType.equals("image/heic")
                    || normalizedContentType.equals("image/heif")
                    || normalizedContentType.equals("image/heic-sequence")
                    || normalizedContentType.equals("image/heif-sequence")) {
                return true;
            }
        }

        String extension = getExtension(resolveOriginalFilename(file));
        if ("heic".equals(extension) || "heif".equals(extension)) {
            return true;
        }

        try (var input = file.getInputStream()) {
            byte[] header = input.readNBytes(32);
            if (header.length < 12) {
                return false;
            }

            String signature = new String(header, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (!"ftyp".equals(signature.substring(4, 8))) {
                return false;
            }

            return signature.contains("heic") || signature.contains("heix")
                    || signature.contains("hevc") || signature.contains("hevx")
                    || signature.contains("heim") || signature.contains("heis")
                    || signature.contains("hevm") || signature.contains("hevs");
        }
    }

    private Long resolveRequesterMemberId(Order order) {
        if (order == null
                || order.getTask() == null
                || order.getTask().getRequestedBy() == null
                || order.getTask().getRequestedBy().getId() == null) {
            throw new IllegalStateException("주문 요청자 정보를 확인할 수 없어 배송완료 이미지를 저장할 수 없습니다.");
        }

        return order.getTask().getRequestedBy().getId();
    }

    private String resolveOriginalFilename(MultipartFile file) {
        String originalFilename = file.getOriginalFilename();

        if (originalFilename == null || originalFilename.isBlank()) {
            return "delivery-image";
        }

        String cleaned = StringUtils.cleanPath(originalFilename);
        String basename = Paths.get(cleaned).getFileName().toString();
        return basename.isBlank() ? "delivery-image" : basename;
    }

    private void registerRollbackFileCleanup(List<Path> paths) {
        if (paths == null || paths.isEmpty()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }

        List<Path> snapshot = List.copyOf(paths);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) {
                    deleteSavedFilesQuietly(snapshot);
                }
            }
        });
    }

    private void deleteSavedFilesQuietly(List<Path> paths) {
        if (paths == null || paths.isEmpty()) {
            return;
        }

        for (Path path : paths) {
            if (path == null) {
                continue;
            }

            try {
                Files.deleteIfExists(com.dev.HiddenBATHAuto.orderv2.V2Files.check(baseUploadPath,path));
            } catch (IOException ignored) {
                // 파일 정리 실패가 원래 예외를 가리지 않도록 무시합니다.
            }
        }
    }

    private String getExtension(String filename) {
        if (filename == null) {
            return null;
        }

        int idx = filename.lastIndexOf('.');

        if (idx < 0 || idx == filename.length() - 1) {
            return null;
        }

        String extension = filename.substring(idx + 1)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");

        return extension.isBlank() ? null : extension;
    }

    private record DeliveryImagePayload(
            String originalFilename,
            String extension,
            String contentType,
            byte[] content
    ) {
    }

    private record SavedDeliveryImage(Path path, String url) {
    }
}
