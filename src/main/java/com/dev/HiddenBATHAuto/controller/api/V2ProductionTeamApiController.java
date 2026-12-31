package com.dev.HiddenBATHAuto.controller.api;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dev.HiddenBATHAuto.orderv2.dto.ProductionBulkCompleteRequest;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.service.production.V2ProductionTeamCommandService;

@PreAuthorize("hasAnyRole('MANAGEMENT','INTERNAL_EMPLOYEE') and principal.teamName == '생산팀'")
@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequestMapping("/api/team/v2/production")
public class V2ProductionTeamApiController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.dev.HiddenBATHAuto.orderv2.V2Identity v2Identity;


	private final V2ProductionTeamCommandService productionTeamCommandService;

	public V2ProductionTeamApiController(V2ProductionTeamCommandService productionTeamCommandService) {
		this.productionTeamCommandService = productionTeamCommandService;
	}

	@PostMapping("/orders/complete")
	public ResponseEntity<?> completeProductionOrders(
			@AuthenticationPrincipal PrincipalDetails principal,
			@RequestBody ProductionBulkCompleteRequest req
	) {
		Member member = v2Identity.member(principal);

		if (member.getTeam() == null || !"생산팀".equals(member.getTeam().getName())) {
			throw new AccessDeniedException("접근 불가");
		}

		List<Long> orderIds = (req == null) ? null : req.getOrderIds();
		if (orderIds == null || orderIds.isEmpty()) {
			return ResponseEntity.badRequest().body("orderIds가 비어있습니다.");
		}

		try {
			int updated = productionTeamCommandService.bulkComplete(member, orderIds);

			return ResponseEntity.ok(Map.of(
					"updatedCount", updated
			));
		} catch (IllegalArgumentException | IllegalStateException e) {
			// ✅ 서버 검증 실패 메시지를 그대로 내려줌
			return ResponseEntity.badRequest().body(e.getMessage());
		}
	}
}