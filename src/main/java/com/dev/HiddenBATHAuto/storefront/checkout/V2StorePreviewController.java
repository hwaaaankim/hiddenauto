package com.dev.HiddenBATHAuto.storefront.checkout;
import com.dev.HiddenBATHAuto.orderv2.V2StorePreviewAccess;

import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductMasterDtos.ApiResponse;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.Answer;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.EvaluateRequest;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductPricingDtos.StatusRequest;
import com.dev.HiddenBATHAuto.service.productmaster.*;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Controller
@RequiredArgsConstructor
@RequestMapping("/customer/v2/shop")
@PreAuthorize("@v2StorePreviewAccess.allowed(authentication.principal)")
public class V2StorePreviewController {
    private final com.dev.HiddenBATHAuto.orderv2.V2OrderAssets answerFiles;
    private final V2StorePreviewAccess access;
    private final SeriesImages images;
    private final V2ShopImages shopImages;

    @GetMapping("/api/assets/series/{product}/{image}") @ResponseBody
    public ResponseEntity<byte[]> seriesImage(@AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable long product,@PathVariable String image){
        long company=access.company(principal);
        if(product<=0) throw new NoSuchElementException();
        storefront.requireVisibleProduct(product,company);
        return images.file(product,image);
    }
    private final V2StorePreviewService preview;
    private final ProductStorefrontService storefront;
    private final ProductStudioService studio;
    private final ProductPricingService prices;
    private final ProductStudioAssetService assets;
    private final ProductStudioExtensionService extension;
    private final com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CompanyDeliveryAddressRepository addresses;

    @GetMapping({"", "/series/{id}", "/products/{id}"})
    public String page(@AuthenticationPrincipal PrincipalDetails principal, HttpSession session, Model model,
            @RequestParam(defaultValue = "name") String subject, @RequestParam(defaultValue = "") String keyword) {
        long company = access.company(principal);
        model.addAttribute("storeToken", access.token(session));
        model.addAttribute("storeUser", company + ":" + principal.getId());
        model.addAttribute("subject", "series".equals(subject) ? "series" : "name");
        model.addAttribute("keyword", keyword.substring(0, Math.min(100, keyword.length())));
        return "front/customer/v2/shop";
    }

    @GetMapping("/api/customer-collections") @ResponseBody
    public Object catalog(@AuthenticationPrincipal PrincipalDetails principal,
            @RequestParam(defaultValue = "false") boolean nonStandard,
            @RequestParam(defaultValue = "name") String subject, @RequestParam(defaultValue = "") String keyword) {
        access.company(principal);
        if (keyword.length() > 100) throw new IllegalArgumentException("검색어는 100자 이내로 입력해 주세요.");
        return shopImages.catalog(storefront.collections(nonStandard, subject, keyword, true, access.company(principal)));
    }

    @GetMapping("/api/customer-series/{id}") @ResponseBody
    public Object series(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable long id) {
        access.company(principal);
        return shopImages.series(storefront.series(id, true, access.company(principal)));
    }

    @PostMapping("/api/customer-series/{id}/configure") @ResponseBody
    public Object configure(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable long id,
            @RequestBody Map<Long, String> options) {
        access.company(principal);
        return shopImages.configuration(storefront.configure(id, options, true, access.company(principal)));
    }

    @GetMapping("/api/products/{id}") @ResponseBody
    public Object detail(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable long id) {
        access.company(principal);
        return shopImages.product(preview.orderable(id, access.company(principal)));
    }

    @PostMapping("/api/products/{id}/customer-evaluate") @ResponseBody
    public Object evaluate(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable long id,
            @RequestBody Map<String, Answer> answers) {
        long company = access.company(principal);
        preview.requireOrderable(id, access.company(principal));
        return ApiResponse.ok(studio.evaluateCustomerPreview(id, answers, preview.actor(company)));
    }

    @PostMapping("/api/products/{id}/pricing/evaluate") @ResponseBody
    public Object price(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable long id,
            @RequestBody EvaluateRequest request) {
        long company = access.company(principal);
        preview.requireOrderable(id, access.company(principal));
        var verified = answerFiles.evaluateCustomerVerified(id, request.answers(), preview.actor(company));
        if (!verified.complete()) {
            throw new IllegalArgumentException("현재 분기의 필수 질문을 먼저 완료해 주세요.");
        }
        return ApiResponse.ok(ProductPricingWire.response(prices.evaluate(id, new EvaluateRequest(null, verified.answers()))));
    }

    @PostMapping("/api/pricing/status") @ResponseBody
    public Object status(@AuthenticationPrincipal PrincipalDetails principal, @RequestBody StatusRequest request) {
        access.company(principal);
        if (request.productIds() == null || request.productIds().size() > 10) throw new IllegalArgumentException("제품을 확인해 주세요.");
        request.productIds().forEach(id -> preview.requireOrderable(id, access.company(principal)));
        return ApiResponse.ok(ProductPricingWire.response(prices.status(request.productIds())));
    }

    @GetMapping("/api/faq/{topicId}") @ResponseBody
    public Object faq(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable long topicId) {
        access.company(principal);
        return shopImages.topics(extension.topics().stream().filter(topic -> topic.id().equals(topicId)).toList());
    }

    @PostMapping(value = "/api/assets/stage", consumes = "multipart/form-data") @ResponseBody
    public Object stage(@AuthenticationPrincipal PrincipalDetails principal, HttpSession session,
            @RequestHeader("X-Store-Token") String token, @RequestPart("files") List<MultipartFile> files) {
        long company = access.company(principal);
        access.check(session, token);
        return ApiResponse.ok(answerFiles.stage(files, preview.actor(company)));
    }

    @GetMapping("/api/assets/{id}") @ResponseBody
    public ResponseEntity<?> file(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable String id,
            @RequestParam(defaultValue = "false") boolean download) {
        long company = access.company(principal);
        try {
            var own = answerFiles.find(id);
            if (own.isPresent()) {
                if (!preview.actor(company).equals(own.get().getCreatedBy())) return missingAsset();
                return answerFiles.content(own.get(), download);
            }
            var file = assets.require(id);
            if (Set.of("PRODUCT", "PROCESS").contains(file.getOwnerType())) {
                storefront.requireVisibleProduct(file.getOwnerId(), company);
            } else if (!Set.of("GROUP", "VALUE", "FAQ", "INPUT").contains(file.getOwnerType())) {
                return missingAsset();
            }
            return assets.content(file, download);
        } catch (NoSuchElementException missing) {
            // Same response for unavailable, unknown and private IDs. Do not expose paths.
            return missingAsset();
        }
    }

    private static ResponseEntity<Void> missingAsset() {
        return ResponseEntity.status(404).cacheControl(org.springframework.http.CacheControl.noStore()).build();
    }

    public record ItemRequest(V2StorePreviewService.Selection selection, boolean bookmark) {}
    public record CheckRequest(V2StorePreviewService.Item item, boolean bookmark) {}
    public record SaveRequest(String kind, String note, V2StorePreviewService.Item item) {}

    @PostMapping("/api/item") @ResponseBody
    public Object item(@AuthenticationPrincipal PrincipalDetails principal, @RequestBody ItemRequest body) {
        return ApiResponse.ok(preview.item(body.selection(), access.company(principal), body.bookmark()));
    }

    @PostMapping("/api/item/check") @ResponseBody
    public Object check(@AuthenticationPrincipal PrincipalDetails principal, @RequestBody CheckRequest body) {
        return ApiResponse.ok(preview.check(body.item(), access.company(principal), body.bookmark()));
    }

    public record MetadataRequest(List<Long> productIds) {}

    @PostMapping("/api/items/metadata") @ResponseBody
    public Object metadata(@AuthenticationPrincipal PrincipalDetails principal, @RequestBody MetadataRequest body) {
        access.company(principal);
        return ApiResponse.ok(preview.cardMetadata(body.productIds(), access.company(principal)));
    }

    @GetMapping("/api/counts") @ResponseBody
    public Object counts(@AuthenticationPrincipal PrincipalDetails principal) {
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(ApiResponse.ok(preview.savedCounts(access.company(principal))));
    }

    @GetMapping("/api/saved") @ResponseBody
    public Object saved(@AuthenticationPrincipal PrincipalDetails principal,
            @RequestParam(required = false) String kind) {
        return ApiResponse.ok(preview.saved(access.company(principal), kind));
    }

    @GetMapping("/api/saved/{id}") @ResponseBody
    public Object savedItem(@AuthenticationPrincipal PrincipalDetails principal, @PathVariable long id) {
        return ApiResponse.ok(preview.saved(access.company(principal), id));
    }

    @PostMapping("/api/saved") @ResponseBody
    public Object save(@AuthenticationPrincipal PrincipalDetails principal, HttpSession session,
            @RequestHeader("X-Store-Token") String token, @RequestBody SaveRequest body) {
        access.check(session, token);
        preview.save(access.company(principal), body.kind(), body.note(), body.item());
        return ApiResponse.ok(true);
    }

    @DeleteMapping("/api/saved/{id}") @ResponseBody
    public Object delete(@AuthenticationPrincipal PrincipalDetails principal, HttpSession session,
            @RequestHeader("X-Store-Token") String token, @PathVariable long id) {
        access.check(session, token);
        preview.remove(access.company(principal), id);
        return ApiResponse.ok(true);
    }

    public record CleanupRequest(String stamp, String kind) {}

    @DeleteMapping("/api/saved/{id}/invalid") @ResponseBody
    public Object removeInvalid(@AuthenticationPrincipal PrincipalDetails principal, HttpSession session,
            @RequestHeader("X-Store-Token") String token, @PathVariable long id, @RequestBody CleanupRequest body) {
        access.check(session, token);
        return ApiResponse.ok(preview.removeInvalid(access.company(principal), id, body.stamp(), body.kind()));
    }

    @GetMapping("/api/checkout") @ResponseBody
    public Object checkoutOptions(@AuthenticationPrincipal PrincipalDetails principal) {
        long company = access.company(principal);
        return ApiResponse.ok(Map.of("methods", V2StoreShipping.METHODS, "companyAddress", preview.companyAddress(company),
                "addresses", addresses.findByCompany_IdOrderByIdAsc(company).stream().map(a -> new V2StorePreviewService.Address(
                    a.getZipCode(), a.getDoName(), a.getSiName(), a.getGuName(), a.getRoadAddress(), a.getJibunAddress(), a.getDetailAddress())).toList(), "points", preview.balance(company),
                "today", preview.today().toString(), "calendarThrough", preview.calendarThrough().toString(), "holidays", preview.holidays().stream().map(Object::toString).toList()));
    }

    @PostMapping("/api/checkout") @ResponseBody
    public Object checkout(@AuthenticationPrincipal PrincipalDetails principal, @RequestBody V2StorePreviewService.Checkout body) {
        return ApiResponse.ok(preview.checkout(access.company(principal), body));
    }

    @ExceptionHandler(V2StorePreviewService.Changed.class)
    @ResponseBody
    public ResponseEntity<?> changed(V2StorePreviewService.Changed e) {
        return ResponseEntity.status(409).body(e.lineKey() == null ? Map.of("message", e.getMessage(), "invalid", e.invalid())
                : Map.of("message", e.getMessage(), "lineKey", e.lineKey(), "invalid", e.invalid()));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class, NoSuchElementException.class})
    @ResponseBody
    public ResponseEntity<?> invalid(RuntimeException e) {
        return ResponseEntity.badRequest().body(Map.of("message", Objects.toString(e.getMessage(), "제품 정보를 다시 확인해 주세요.")));
    }
}
