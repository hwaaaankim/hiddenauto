package com.dev.HiddenBATHAuto.controller.api;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderStatusService;

import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RestController
@RequiredArgsConstructor
@RequestMapping("/management/v2/api/non-standard-task-list-second")
public class V2NonStandardTaskListSecondBulkConfirmApiController {

	private final V2OrderStatusService orderStatusService;

	@PostMapping("/bulk-confirm")
	public ResponseEntity<BulkConfirmResponse> bulkConfirm(@RequestBody BulkConfirmRequest request, @org.springframework.security.core.annotation.AuthenticationPrincipal com.dev.HiddenBATHAuto.model.auth.PrincipalDetails actor) {
		try {
			int confirmedCount = orderStatusService.bulkConfirmRequestedOrders(
					request != null ? request.orderIds() : null, java.util.Map.of(), actor.getUsername(),actor.getName(),actor.getId()
			);

			return ResponseEntity.ok(new BulkConfirmResponse(
					true,
					confirmedCount + "건의 오더가 승인완료로 변경되었습니다.",
					confirmedCount
			));
		} catch (IllegalArgumentException | IllegalStateException e) {
			return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new BulkConfirmResponse(
					false,
					e.getMessage(),
					0
			));
		} catch (Exception e) {
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new BulkConfirmResponse(
					false,
					"일괄 컨펌 처리 중 오류가 발생했습니다.",
					0
			));
		}
	}

	public record BulkConfirmRequest(List<Long> orderIds) {
	}

	public record BulkConfirmResponse(boolean success, String message, int confirmedCount) {
	}
}
