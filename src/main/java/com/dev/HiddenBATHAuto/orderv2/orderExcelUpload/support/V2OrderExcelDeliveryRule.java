package com.dev.HiddenBATHAuto.orderv2.orderExcelUpload.support;

public enum V2OrderExcelDeliveryRule {
    DIRECT("DIRECT", "직배송", "직배송", true),
    SITE("SITE", "현장배송", "현장배송", true),
    CARGO("CARGO", "화물", "화물", false),
    VISIT("VISIT", "방문", "방문", false),
    PARCEL("PARCEL", "택배", "택배", false),
    UNDELIVERED("UNDELIVERED", "미배송", "미배송", false);

    private final String code;
    private final String label;
    private final String deliveryMethodName;
    private final boolean handlerAssignable;

    V2OrderExcelDeliveryRule(String code, String label, String deliveryMethodName, boolean handlerAssignable) {
        this.code = code;
        this.label = label;
        this.deliveryMethodName = deliveryMethodName;
        this.handlerAssignable = handlerAssignable;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getDeliveryMethodName() {
        return deliveryMethodName;
    }

    public boolean isHandlerAssignable() {
        return handlerAssignable;
    }

    /** 담당자 자동배정에 현장주소를 사용하는 배송수단입니다. */
    public boolean needsSiteAddressForAssignment() {
        return this == SITE;
    }

    /** 저장/표시 시 현장주소를 실제 배송지로 사용하는 배송수단입니다. */
    public boolean usesSiteAddress() {
        return this == SITE || this == CARGO;
    }

    public boolean isNoHandlerRule() {
        return this == CARGO || this == VISIT || this == PARCEL || this == UNDELIVERED;
    }

    public static V2OrderExcelDeliveryRule fromCode(String code) {
        if (code == null || code.trim().isBlank()) {
            return DIRECT;
        }
        String normalized = code.trim();
        for (V2OrderExcelDeliveryRule value : values()) {
            if (value.code.equalsIgnoreCase(normalized) || value.name().equalsIgnoreCase(normalized)) {
                return value;
            }
        }
        return DIRECT;
    }
}
