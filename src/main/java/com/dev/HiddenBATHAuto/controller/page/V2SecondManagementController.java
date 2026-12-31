package com.dev.HiddenBATHAuto.controller.page;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import lombok.RequiredArgsConstructor;


@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Controller
@RequestMapping("/management/v2")
@RequiredArgsConstructor
public class V2SecondManagementController {

    @GetMapping("/productOrderAdd")
    public String productOrderAdd() {
        return "administration/v2/management/order/insert/productOrderAdd.html";
    }
}