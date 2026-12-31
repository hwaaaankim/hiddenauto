package com.dev.HiddenBATHAuto.orderv2.dto.delivery;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DeliveryReorderByTaskResponse {
    private List<Long> pendingOrderIds;
}