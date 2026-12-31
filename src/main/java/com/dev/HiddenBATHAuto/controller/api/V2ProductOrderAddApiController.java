package com.dev.HiddenBATHAuto.controller.api;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderAddRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderAddSaveResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderCompanyDeliveryAddressResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderCompanyOptionResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderCompanyOrdererInfoResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderDeliveryMethodResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderMemberOptionResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.productOrderAdd.ProductOrderSimpleOptionResponse;
import com.dev.HiddenBATHAuto.orderv2.service.productOrderAdd.V2ProductOrderAddCommandService;
import com.dev.HiddenBATHAuto.orderv2.service.productOrderAdd.V2ProductOrderAddQueryService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequestMapping("/management/v2/api/product-order-add")
@RequiredArgsConstructor
@Validated
public class V2ProductOrderAddApiController {

    private final V2ProductOrderAddQueryService queryService;
    private final V2ProductOrderAddCommandService commandService;

    @GetMapping("/companies")
    public List<ProductOrderCompanyOptionResponse> searchCompanies(
            @RequestParam(required = false) String keyword
    ) {
        return queryService.searchCompanies(keyword);
    }

    @GetMapping("/companies/{companyId}/delivery-addresses")
    public List<ProductOrderCompanyDeliveryAddressResponse> getCompanyDeliveryAddresses(
            @PathVariable Long companyId
    ) {
        return queryService.getCompanyDeliveryAddresses(companyId);
    }

    @GetMapping("/companies/{companyId}/orderer-infos")
    public List<ProductOrderCompanyOrdererInfoResponse> getCompanyOrdererInfos(
            @PathVariable Long companyId
    ) {
        return queryService.getCompanyOrdererInfos(companyId);
    }

    @GetMapping("/delivery-methods")
    public List<ProductOrderDeliveryMethodResponse> getDeliveryMethods() {
        return queryService.getDeliveryMethods();
    }

    @GetMapping("/delivery-handlers")
    public List<ProductOrderMemberOptionResponse> searchDeliveryHandlers(
            @RequestParam(required = false) String keyword
    ) {
        return queryService.searchDeliveryHandlers(keyword);
    }

    @GetMapping("/standard-categories")
    public List<ProductOrderSimpleOptionResponse> getStandardCategories() {
        return queryService.getStandardCategories();
    }

    @GetMapping("/standard-series")
    public List<ProductOrderSimpleOptionResponse> getStandardSeries(
            @RequestParam Long categoryId
    ) {
        return queryService.getStandardSeries(categoryId);
    }

    @GetMapping("/production-categories")
    public List<ProductOrderSimpleOptionResponse> getProductionCategories(
            @RequestParam(required = false) String keyword
    ) {
        return queryService.getProductionCategories(keyword);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProductOrderAddSaveResponse> createProductOrder(
            @Valid @RequestPart("request") ProductOrderAddRequest request,
            MultipartHttpServletRequest multipartRequest,
            Authentication authentication
    ) {
        try {
            ProductOrderAddSaveResponse response = commandService.create(
                    request,
                    multipartRequest.getMultiFileMap(),
                    resolveAuthenticatedUsername(authentication),
                    org.springframework.util.StringUtils.hasText(multipartRequest.getParameter("appendTask")) ? Long.valueOf(multipartRequest.getParameter("appendTask")):null
            );
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(new ProductOrderAddSaveResponse(false, e.getMessage(), null));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(new ProductOrderAddSaveResponse(false, "발주 등록 중 오류가 발생했습니다.", null));
        }
    }

    private String resolveAuthenticatedUsername(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            return null;
        }

        return authentication.getName().trim();
    }
}
