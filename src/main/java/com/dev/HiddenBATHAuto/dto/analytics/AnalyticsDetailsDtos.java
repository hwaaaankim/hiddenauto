package com.dev.HiddenBATHAuto.dto.analytics;
import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
public final class AnalyticsDetailsDtos {
 private AnalyticsDetailsDtos() {}
 @Data @Builder @NoArgsConstructor @AllArgsConstructor
 public static class Scope {
  private String mode; // ALL/COMPANY/PRODUCT/PERIOD
  private Long companyId;
  private Boolean standard;
  private List<String> path;
  private String period;
  private String deliveryMethod;
  private String deliveryHandler;
  private String siteKey;
 }
 @Data public static class Request {
  private AnalyticsQueryRequest query;
  private Scope scope;
  private String kind="ALL";
  private String keyword;
  private String day;
  private String sortKey="date";
  private String sortDir="desc";
  private int page;
  private int size=50;
  private int sitePage;
  private int siteSize=10;
 }
 @Data @Builder public static class Row {
  private Long orderId;
  private Long taskId;
  private String deliveryHandler;
  private String deliveryDate;
  private String deliveryAddress;
  private String siteIssue;
  private String date;
  private String dateTime;
  private Long companyId;
  private String companyName;
  private String type;
  private String category;
  private String series;
  private String product;
  private String color;
  private String size;
  private String kind;
  private String kindCode;
  private long quantity;
  private long supplyAmount;
  private long vatAmount;
  private long amount;
  private long recognizedAmount;
  private long pendingAmount;
  private String status;
  private String deliveryMethod;
 }
 @Data @Builder public static class Day {
  private String date;
  private long count;
 }
 @Data @Builder public static class Response {
  private List<HandlerSummary> handlers;
  private List<MethodSummary> methods;
  private SitePage sites;
  private List<Row> rows;
  private List<Day> days;
  private long totalRows;
  private Map<String,Long> totals;
  private int page;
  private int size;
 }
 @Data @Builder public static class HandlerSummary {
  private String key;
  private String name;
  private Map<String,Long> metrics;
 }
 @Data @Builder public static class MethodSummary {
  private String key;
  private String name;
  private boolean site;
  private Map<String,Long> metrics;
 }
 @Data @Builder public static class SiteSummary {
  private String key;
  private String date;
  private String address;
  private String method;
  private String handler;
  private String companies;
  private long orderCount;
  private long quantity;
  private long completedOrderCount;
 }
 @Data @Builder public static class SitePage {
  private List<SiteSummary> rows;
  private long totalRows;
  private long unresolvedOrderCount;
  private int page;
  private int size;
 }
}
