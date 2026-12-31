package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.support;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder(toBuilder = true)
public class V2ResolvedExternalAddress {
    private final boolean resolved;
    private final String source;
    private final String zipCode;
    private final String doName;
    private final String siName;
    private final String guName;
    private final String roadAddress;
    private final String jibunAddress;
    private final String buildingName;
    private final java.util.List<String> providerWarnings;
}
