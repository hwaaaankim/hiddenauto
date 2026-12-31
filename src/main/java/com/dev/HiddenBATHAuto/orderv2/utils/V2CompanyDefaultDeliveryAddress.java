package com.dev.HiddenBATHAuto.orderv2.utils;

import com.dev.HiddenBATHAuto.orderv2.utils.KoreanAdministrativeRegionNormalizer;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;

/** Shared by Excel registration and admin direct-delivery preview. */
public record V2CompanyDefaultDeliveryAddress(
        String zipCode, String doName, String siName, String guName,
        String roadAddress, String detailAddress, boolean fallbackUsed) {
    public static V2CompanyDefaultDeliveryAddress from(Company company) {
        if (company == null) return new V2CompanyDefaultDeliveryAddress("", "", "", "", "", "", false);
        String road = meaningful(company.getRoadAddress());
        String detail = meaningful(company.getDetailAddress());
        boolean fallback = road.isBlank() && detail.isBlank();
        if (fallback) {
            road = meaningful(company.getOriginAddress());
            if (road.isBlank()) road = meaningful(company.getJibunAddress());
        }
        return new V2CompanyDefaultDeliveryAddress(meaningful(company.getZipCode()),
                KoreanAdministrativeRegionNormalizer.canonicalProvinceName(company.getDoName() == null ? "" : company.getDoName().trim()),
                meaningful(company.getSiName()), meaningful(company.getGuName()), road, detail,
                fallback && !road.isBlank());
    }
    private static String meaningful(String value) {
        String text = value == null ? "" : value.trim();
        return text.equals("-") || text.equals("–") || text.equals("—") ? "" : text;
    }
}
