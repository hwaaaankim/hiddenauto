package com.dev.HiddenBATHAuto.orderv2;


public final class V2Tables {
    static final java.util.Set<String> TABLES=java.util.Set.of("tb_task","tb_task_history","tb_order","tb_order_history","tb_order_item","tb_order_image","tb_order_change_event","tb_order_change_field","tb_order_change_impact","tb_order_check_status","tb_order_member_check_status","tb_order_work_revision","tb_order_notification","tb_order_notification_policy","tb_delivery_order_index","tb_task_company_note_archive","tb_store_preview_saved");
    /** Reject explicit legacy order SQL, and never flush a shared catalog, account or address through V2. */
    public static final class Isolation implements org.hibernate.resource.jdbc.spi.StatementInspector {
        private static final java.util.regex.Pattern LEGACY=java.util.regex.Pattern.compile(
            "\\b(?:"+String.join("|",TABLES)+")\\b",java.util.regex.Pattern.CASE_INSENSITIVE);
        private static final java.util.regex.Pattern WRITE=java.util.regex.Pattern.compile(
            "^\\s*(?:update|insert\\s+into|delete\\s+from|replace\\s+into|merge\\s+into)\\s+(?!tb_v2_)",java.util.regex.Pattern.CASE_INSENSITIVE);
        @Override public String inspect(String sql){
            String clean=sql.replace("`","").replaceAll("(?s)/\\*.*?\\*/","").strip();
            if(LEGACY.matcher(clean).find() || WRITE.matcher(clean).find())
                throw new IllegalStateException("V2 발주 데이터 격리 규칙을 위반한 쿼리입니다.");
            return sql;
        }
    }
}
