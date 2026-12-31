package com.dev.HiddenBATHAuto.controller.api;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchBulkDtos.*;
import com.dev.HiddenBATHAuto.orderv2.dto.dispatch.DispatchDtos.DispatchOrderRowDto;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2MemberRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.caculate.V2DeliveryMethodRepository;
import com.dev.HiddenBATHAuto.orderv2.service.dispatch.V2DispatchTeamService;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryMethodAssignmentPolicy;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequestMapping("/admin/v2/order-management")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class V2AdminOrderManagementController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;

    private final V2DispatchTeamService service;
    private final V2DeliveryMethodRepository methods;
    private final V2MemberRepository members;

    @GetMapping("/options")
    public Map<String, Object> options() {
        return Map.of("methods", methods.findAll(Sort.by("id")).stream().map(m -> Map.of(
                "id", m.getId(), "name", m.getMethodName(),
                "handlerRequired", V2DeliveryMethodAssignmentPolicy.requiresHandler(m),
                "handlerAllowed", V2DeliveryMethodAssignmentPolicy.allowsHandler(m),
                "site", V2DeliveryMethodAssignmentPolicy.containsKeyword(m.getMethodName(), "현장배송"))).toList(),
                "handlers", members.findByTeam_NameAndEnabledTrueOrderByNameAscUsernameAsc("배송팀").stream()
                        .map(m -> Map.of("id", m.getId(), "name", m.getName() + " (" + m.getUsername() + ")")).toList());
    }

    @PostMapping("/preview")
    public List<DispatchOrderRowDto> preview(@RequestBody OrderManagementPreviewRequest request,
            @AuthenticationPrincipal PrincipalDetails principal) {
        return service.getAdminOrderManagementPreview(request.getOrderIds(), v2Identity.member(principal));
    }

    @PostMapping("/direct-delivery-preview")
    public List<DirectDeliveryPreviewRow> directDeliveryPreview(@RequestBody DirectDeliveryPreviewRequest request,
            @AuthenticationPrincipal PrincipalDetails principal) {
        return service.getAdminDirectDeliveryPreview(request.getOrderIds(), request.getPreferredDeliveryDate(), v2Identity.member(principal));
    }

    @PostMapping("/region-handler")
    public RegionHandlerMatchResponse regionHandler(@RequestBody RegionHandlerMatchRequest request,
            @AuthenticationPrincipal PrincipalDetails principal) {
        return service.findAdminRegionHandler(request, v2Identity.member(principal));
    }

    @PostMapping
    public OrderManagementSaveResponse save(@RequestBody OrderManagementSaveRequest request,
            @AuthenticationPrincipal PrincipalDetails principal) {
        return service.saveAdminOrderManagement(request, v2Identity.member(principal));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String,String> invalid(RuntimeException error) { return Map.of("message", error.getMessage()); }
}
