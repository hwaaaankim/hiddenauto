package com.dev.HiddenBATHAuto.service.analytics;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import com.dev.HiddenBATHAuto.model.task.Order;
import com.dev.HiddenBATHAuto.utils.DeliveryAddressNormalizationUtil;

/** A site is one scheduled date, actual address, method ID and assigned handler ID. */
public final class AnalyticsSiteGrouping {
    private AnalyticsSiteGrouping() {}
    private static final Pattern NUMBERS = Pattern.compile("[0-9]+");
    private static final Pattern POSTAL_PARENTHESES = Pattern.compile("\\(\\s*[0-9]{5}\\s*\\)");

    public record Key(LocalDate date, String addressKey, List<String> numberParts, Long methodId, Long handlerId) {}
    public record Info(Key key, String token, String date, String address, String issue) {
        public boolean known() { return key != null; }
    }

    public static Info inspect(Order order) {
        return inspect(order,AnalyticsDeliveryPolicy.classify(order.getDeliveryMethod()));
    }
    public static Info inspect(Order order,AnalyticsDeliveryPolicy.Classification classification) {
        if (!classification.site()) return new Info(null, "", "", "", "");
        LocalDate date = order.getPreferredDeliveryDate() == null ? null : order.getPreferredDeliveryDate().toLocalDate();
        var address = actualAddress(order);
        String display = Normalizer.normalize(address.display(), Normalizer.Form.NFKC);
        var numbers = NUMBERS.matcher(POSTAL_PARENTHESES.matcher(display).replaceAll("")).results().map(m -> m.group()).toList();
        var issues = new ArrayList<String>();
        if (date == null) issues.add("출고일 미지정");
        if (!address.key().startsWith("ROAD|") || numbers.isEmpty()) issues.add("실제 배송지 확인필요");
        Long methodId = order.getDeliveryMethod() == null ? null : order.getDeliveryMethod().getId();
        Long handlerId = order.getAssignedDeliveryHandler() == null ? null : order.getAssignedDeliveryHandler().getId();
        if (methodId == null) issues.add("배송수단 식별정보 없음");
        if (handlerId == null) issues.add("배송 담당자 미지정");
        if (!issues.isEmpty()) return new Info(null, "", date == null ? "미지정" : date.toString(), address.display(), String.join(" · ", issues));
        // Numeric token boundaries prevent e.g. road number 12 + detail 3 from matching 1 + 23.
        Key key = new Key(date, address.key(), numbers, methodId, handlerId);
        return new Info(key, token(key), date.toString(), address.display(), "");
    }

    public static DeliveryAddressNormalizationUtil.AddressValue actualAddress(Order order) {
        return order.hasMeaningfulSiteDeliveryAddress()
                ? DeliveryAddressNormalizationUtil.build(order.getSiteZipCode(), order.getSiteDoName(), order.getSiteSiName(), order.getSiteGuName(), order.getSiteRoadAddress(), order.getSiteDetailAddress())
                : DeliveryAddressNormalizationUtil.build(order.getZipCode(), order.getDoName(), order.getSiName(), order.getGuName(), order.getRoadAddress(), order.getDetailAddress());
    }

    private static String token(Key key) {
        var fields = new ArrayList<String>();
        fields.add(key.date().toString()); fields.add(key.addressKey());
        fields.add(String.join(",", key.numberParts())); fields.add(key.methodId().toString()); fields.add(key.handlerId().toString());
        var encoded = new StringBuilder();
        for (String value : fields) encoded.append(value.length()).append(':').append(value);
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded.toString().getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException exception) { throw new IllegalStateException("현장 식별정보를 구성하지 못했습니다.", exception); }
    }
}
