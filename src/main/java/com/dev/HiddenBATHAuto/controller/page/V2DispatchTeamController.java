package com.dev.HiddenBATHAuto.controller.page;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkDeliveryMethodChangeRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkDeliveryMethodChangeResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkDeliveryMethodPreviewRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkDeliveryMethodPreviewResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkHandlerChangePreviewRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkHandlerChangePreviewResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkHandlerChangeRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.BulkHandlerChangeResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.OrderManagementPreviewRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.OrderManagementSaveRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.OrderManagementSaveResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.BulkDispatchCompleteRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.BulkDispatchCompleteResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DeliveryMethodDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderSearchRequest;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderSearchResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.ProvinceChildrenResponse;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.RegionOptionDto;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.UpdateDeliveryMethodRequest;
import com.dev.HiddenBATHAuto.orderv2.model.auth.City;
import com.dev.HiddenBATHAuto.orderv2.model.auth.District;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Province;
import com.dev.HiddenBATHAuto.orderv2.model.auth.TeamCategory;
import com.dev.HiddenBATHAuto.orderv2.model.caculate.DeliveryMethod;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CityRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2DistrictRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2MemberRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2ProvinceRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2TeamCategoryRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.caculate.V2DeliveryMethodRepository;
import com.dev.HiddenBATHAuto.orderv2.service.dispatch.V2DispatchTeamService;

import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Controller
@RequestMapping("/team/v2")
@PreAuthorize("hasAnyRole('MANAGEMENT', 'INTERNAL_EMPLOYEE') and principal.teamName == '출고팀'")
@RequiredArgsConstructor
public class V2DispatchTeamController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;


    private static final Long PRODUCTION_TEAM_ID = 2L;
    private static final List<String> DISPATCH_PRODUCT_CATEGORY_NAMES = List.of(
            "슬라이드장",
            "상부장",
            "하부장",
            "플랩장",
            "거울",
            "LED거울",
            "욕실용품"
    );

    private final V2DispatchTeamService dispatchTeamService;
    private final V2TeamCategoryRepository teamCategoryRepository;
    private final V2DeliveryMethodRepository deliveryMethodRepository;
    private final V2ProvinceRepository provinceRepository;
    private final V2CityRepository cityRepository;
    private final V2DistrictRepository districtRepository;
    private final V2MemberRepository memberRepository;

    @GetMapping("/dispatchList")
    public String dispatchList(
            @AuthenticationPrincipal PrincipalDetails principal,
            Model model
    ) {
        Member loginMember = v2Identity.member(principal);
        dispatchTeamService.validateDispatchTeamMember(loginMember);

        List<TeamCategory> productCategories = teamCategoryRepository.findByTeamName("생산팀")
                .stream()
                .filter(category -> category != null
                        && category.getName() != null
                        && category.getTeam() != null
                        && java.util.Objects.equals(PRODUCTION_TEAM_ID, category.getTeam().getId())
                        && DISPATCH_PRODUCT_CATEGORY_NAMES.contains(category.getName().trim()))
                .sorted((left, right) -> Integer.compare(
                        DISPATCH_PRODUCT_CATEGORY_NAMES.indexOf(left.getName().trim()),
                        DISPATCH_PRODUCT_CATEGORY_NAMES.indexOf(right.getName().trim())
                ))
                .toList();
        List<DeliveryMethod> deliveryMethods = deliveryMethodRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        List<Province> provinces = provinceRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        List<Member> deliveryHandlers =
                memberRepository.findByTeam_NameAndEnabledTrueOrderByNameAscUsernameAsc("배송팀");

        model.addAttribute("productCategories", productCategories);
        model.addAttribute("deliveryMethods", deliveryMethods);
        model.addAttribute("deliveryHandlers", deliveryHandlers);
        model.addAttribute("provinces", provinces);
        model.addAttribute("today", LocalDate.now());

        return "administration/v2/team/dispatch/dispatchList";
    }

    @PostMapping("/dispatchList/api/orders/search")
    @ResponseBody
    public ResponseEntity<DispatchOrderSearchResponse> searchOrders(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody(required = false) DispatchOrderSearchRequest request
    ) {
        DispatchOrderSearchResponse response =
                dispatchTeamService.searchDispatchOrders(request, v2Identity.member(principal));

        return ResponseEntity.ok(response);
    }

    @PostMapping("/dispatchList/api/orders/excel")
    @ResponseBody
    public ResponseEntity<byte[]> downloadExcel(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody(required = false) DispatchOrderSearchRequest request
    ) {
        byte[] excelBytes = dispatchTeamService.createDispatchOrdersExcel(request, v2Identity.member(principal));

        String filename = "출고팀_업무현황_" + LocalDate.now() + ".xlsx";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        ));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(filename, StandardCharsets.UTF_8)
                .build());
        headers.setContentLength(excelBytes.length);

        return new ResponseEntity<>(excelBytes, headers, HttpStatus.OK);
    }

    @PostMapping("/dispatchList/api/orders/complete")
    @ResponseBody
    public ResponseEntity<BulkDispatchCompleteResponse> completeDispatchOrders(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody BulkDispatchCompleteRequest request
    ) {
        BulkDispatchCompleteResponse response =
                dispatchTeamService.completeDispatchOrders(
                        request != null ? request.getOrderIds() : List.of(),
                        v2Identity.member(principal)
                );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/dispatchList/api/orders/order-management/preview")
    @ResponseBody
    public ResponseEntity<List<com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderRowDto>>
            previewOrderManagement(
                    @AuthenticationPrincipal PrincipalDetails principal,
                    @RequestBody(required = false) OrderManagementPreviewRequest request
            ) {
        return ResponseEntity.ok(dispatchTeamService.getOrderManagementPreview(
                request != null ? request.getOrderIds() : List.of(),
                v2Identity.member(principal)
        ));
    }

    @PostMapping("/dispatchList/api/orders/order-management")
    @ResponseBody
    public ResponseEntity<OrderManagementSaveResponse> saveOrderManagement(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody OrderManagementSaveRequest request
    ) {
        return ResponseEntity.ok(dispatchTeamService.saveOrderManagement(
                request,
                v2Identity.member(principal)
        ));
    }

    @PostMapping("/dispatchList/api/orders/bulk-handler/preview")
    @ResponseBody
    public ResponseEntity<BulkHandlerChangePreviewResponse> previewBulkHandlerChange(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody(required = false) BulkHandlerChangePreviewRequest request
    ) {
        BulkHandlerChangePreviewResponse response =
                dispatchTeamService.previewBulkHandlerChange(
                        request != null ? request.getOrderIds() : List.of(),
                        v2Identity.member(principal)
                );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/dispatchList/api/orders/bulk-handler")
    @ResponseBody
    public ResponseEntity<BulkHandlerChangeResponse> bulkChangeDeliveryHandler(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody BulkHandlerChangeRequest request
    ) {
        BulkHandlerChangeResponse response =
                dispatchTeamService.bulkChangeDeliveryHandler(
                        request,
                        v2Identity.member(principal)
                );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/dispatchList/api/orders/bulk-delivery-method/preview")
    @ResponseBody
    public ResponseEntity<BulkDeliveryMethodPreviewResponse> previewBulkDeliveryMethodChange(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody(required = false) BulkDeliveryMethodPreviewRequest request
    ) {
        BulkDeliveryMethodPreviewResponse response =
                dispatchTeamService.previewBulkDeliveryMethodChange(
                        request != null ? request.getOrderIds() : List.of(),
                        request != null ? request.getDeliveryMethodId() : null,
                        v2Identity.member(principal)
                );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/dispatchList/api/orders/bulk-delivery-method")
    @ResponseBody
    public ResponseEntity<BulkDeliveryMethodChangeResponse> bulkChangeDeliveryMethod(
            @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody BulkDeliveryMethodChangeRequest request
    ) {
        BulkDeliveryMethodChangeResponse response =
                dispatchTeamService.bulkChangeDeliveryMethod(
                        request,
                        v2Identity.member(principal)
                );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/dispatchList/api/orders/{orderId}/delivery-method")
    @ResponseBody
    public ResponseEntity<DeliveryMethodDto> updateDeliveryMethod(
            @AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable Long orderId,
            @RequestBody UpdateDeliveryMethodRequest request
    ) {
        DeliveryMethodDto response =
                dispatchTeamService.updateDeliveryMethod(
                        orderId,
                        request != null ? request.getDeliveryMethodId() : null,
                        request != null ? request.getDeliveryHandlerId() : null,
                        v2Identity.member(principal)
                );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/dispatchList/api/regions/provinces")
    @ResponseBody
    public ResponseEntity<List<RegionOptionDto>> getProvinces() {
        List<RegionOptionDto> result = provinceRepository.findAll(Sort.by(Sort.Direction.ASC, "id"))
                .stream()
                .map(this::toRegionOptionDto)
                .toList();

        return ResponseEntity.ok(result);
    }

    @GetMapping("/dispatchList/api/regions/provinces/{provinceId}/children")
    @ResponseBody
    public ResponseEntity<ProvinceChildrenResponse> getProvinceChildren(
            @PathVariable Long provinceId
    ) {
        List<RegionOptionDto> cities = cityRepository.findByProvinceIdOrderByIdAsc(provinceId)
                .stream()
                .map(this::toRegionOptionDto)
                .toList();

        List<RegionOptionDto> directDistricts = districtRepository.findByProvinceIdAndCityIsNullOrderByIdAsc(provinceId)
                .stream()
                .map(this::toRegionOptionDto)
                .toList();

        ProvinceChildrenResponse response = ProvinceChildrenResponse.builder()
                .cities(cities)
                .districts(directDistricts)
                .build();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/dispatchList/api/regions/cities/{cityId}/districts")
    @ResponseBody
    public ResponseEntity<List<RegionOptionDto>> getCityDistricts(
            @PathVariable Long cityId
    ) {
        List<RegionOptionDto> districts = districtRepository.findByCityIdOrderByIdAsc(cityId)
                .stream()
                .map(this::toRegionOptionDto)
                .toList();

        return ResponseEntity.ok(districts);
    }

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleAccessDeniedException(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of(
                        "success", false,
                        "message", e.getMessage()
                ));
    }

    @ExceptionHandler(Exception.class)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> handleException(Exception e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of(
                        "success", false,
                        "message", e.getMessage() != null ? e.getMessage() : "요청 처리 중 오류가 발생했습니다."
                ));
    }

    private RegionOptionDto toRegionOptionDto(Province province) {
        return RegionOptionDto.builder()
                .id(province.getId())
                .name(province.getName())
                .build();
    }

    private RegionOptionDto toRegionOptionDto(City city) {
        return RegionOptionDto.builder()
                .id(city.getId())
                .name(city.getName())
                .build();
    }

    private RegionOptionDto toRegionOptionDto(District district) {
        return RegionOptionDto.builder()
                .id(district.getId())
                .name(district.getName())
                .build();
    }
}
