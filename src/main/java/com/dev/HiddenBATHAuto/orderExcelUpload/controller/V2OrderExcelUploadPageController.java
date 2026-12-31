package com.dev.HiddenBATHAuto.orderExcelUpload.controller;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Controller
public class V2OrderExcelUploadPageController {

    @GetMapping("/management/v2/order-excel-upload")
    public String page() {
        return "administration/v2/orderExcelUpload/orderExcelUpload";
    }
}
