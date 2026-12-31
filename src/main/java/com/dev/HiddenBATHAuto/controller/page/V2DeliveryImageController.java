package com.dev.HiddenBATHAuto.controller.page;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CompanyRepository;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderService;
import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequestMapping("/team/v2/delivery-tools")
@PreAuthorize("hasAnyRole('MANAGEMENT', 'INTERNAL_EMPLOYEE') and principal.teamName == '배송팀'")
@RequiredArgsConstructor
public class V2DeliveryImageController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;

    private final V2OrderService orderService;
    private final V2CompanyRepository companyRepository;

    @GetMapping("/companies")
    public List<String> companies(@RequestParam(defaultValue = "") String keyword) {
        if (keyword.isBlank()) return List.of();
        return companyRepository.findTop50ByCompanyNameContainingOrderByCompanyNameAsc(keyword.trim())
                .stream().map(c -> c.getCompanyName()).distinct().toList();
    }

    @GetMapping("/{orderId}/images")
    public List<V2OrderService.DeliveryImageView> images(@AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable Long orderId) {
        return orderService.getCompletedDeliveryImages(v2Identity.member(principal), orderId);
    }

    @PostMapping("/{orderId}/images")
    public List<V2OrderService.DeliveryImageView> save(@AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable Long orderId,
            @RequestParam(required = false) List<Long> expectedIds,
            @RequestParam(required = false) List<Long> keepIds,
            @RequestParam(value = "files", required = false) List<MultipartFile> files) throws IOException {
        return orderService.replaceCompletedDeliveryImages(v2Identity.member(principal), orderId, expectedIds, keepIds, files);
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class, AccessDeniedException.class})
    public ResponseEntity<?> invalid(RuntimeException ex) {
        return ResponseEntity.status(ex instanceof AccessDeniedException ? 403 : 400)
                .body(Map.of("message", ex.getMessage()));
    }
}
