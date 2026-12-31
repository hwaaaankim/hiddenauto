package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.support;

import java.util.ArrayList;
import java.util.List;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class V2ParsedSiteAddress {
    private String raw;
    private String addressPart;
    private String contactPart;
    private String zipCode;
    private String doName;
    private String siName;
    private String guName;
    private String roadAddress;
    private String detailAddress;
    private String originalRoadAddress;
    private String addressCorrectionText;
    private String jibunAddress;
    private String recipientName;
    private String recipientPhone;
    private boolean externalResolved;
    private String externalSource;
    private List<String> warnings = new ArrayList<>();
}
