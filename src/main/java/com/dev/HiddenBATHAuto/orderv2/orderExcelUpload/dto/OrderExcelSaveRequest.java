package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.dto;

import java.util.ArrayList;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class OrderExcelSaveRequest {
    private List<OrderExcelSaveGroupRequest> groups = new ArrayList<>();
}
