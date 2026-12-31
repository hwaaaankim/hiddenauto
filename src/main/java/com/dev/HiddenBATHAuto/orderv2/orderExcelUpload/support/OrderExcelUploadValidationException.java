package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.support;

import java.util.ArrayList;
import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.dto.OrderExcelIssueDto;

import lombok.Getter;

@Getter
public class OrderExcelUploadValidationException extends RuntimeException {
    private final List<OrderExcelIssueDto> issues;

    public OrderExcelUploadValidationException(String message, List<OrderExcelIssueDto> issues) {
        super(message);
        this.issues = issues == null ? new ArrayList<>() : issues;
    }
}
