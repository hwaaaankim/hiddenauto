package com.dev.HiddenBATHAuto.controller.amount;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.io.IOException;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.dev.HiddenBATHAuto.orderv2.service.amount.V2AmountSalesVoucherExportService;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Controller
@RequestMapping("/admin/v2/amount-excel")
@RequiredArgsConstructor
public class V2AmountExcelAdminController {

    private final V2AmountSalesVoucherExportService salesVoucherExportService;

    @GetMapping("/sales-voucher-download")
    public void downloadSalesVoucher(@RequestParam(required = false) String keyword,
                         @RequestParam(required = false) String keywordFields,
                         @RequestParam(required = false) String keywordMatch,
            @RequestParam(required = false) Long deliveryMethodId,
                                     @RequestParam(required = false) String orderIdFrom,
                                     @RequestParam(required = false) String orderIdTo,
                                     @RequestParam(required = false) String orderId,
                                     @RequestParam(required = false) String productName,
                                     @RequestParam(required = false, defaultValue = "all") String dateCriteria,
                                     @RequestParam(required = false) String startDate,
                                     @RequestParam(required = false) String endDate,
                                     @RequestParam(required = false, defaultValue = "all") String productCategoryId,
                                     @RequestParam(required = false, defaultValue = "all") String orderStatus,
                                     @RequestParam(required = false, defaultValue = "all") String standard,
                                     @RequestParam(required = false, defaultValue = "orderDate") String sortField,
                                     @RequestParam(required = false, defaultValue = "desc") String sortDir,
                                     HttpServletResponse response) throws IOException {
        salesVoucherExportService.downloadSalesVoucher(
                keyword,
                orderIdFrom,
                orderIdTo,
                orderId,
                productName,
                dateCriteria,
                startDate,
                endDate,
                productCategoryId,
                orderStatus,
                standard,
                sortField,
                sortDir,
                keywordFields, keywordMatch, deliveryMethodId, response
        );
    }
}
