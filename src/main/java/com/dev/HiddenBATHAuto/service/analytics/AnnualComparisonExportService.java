package com.dev.HiddenBATHAuto.service.analytics;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.stereotype.Service;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonResponse;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonResponse.Change;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonResponse.YearValue;

@Service
public class AnnualComparisonExportService {
    private static final String[] COLORS = {"#2563eb", "#0f8a7b", "#d97706", "#9333ea", "#dc2626", "#0891b2", "#4d7c0f", "#be185d", "#475569", "#a16207"};
    public static String yearColor(List<Integer> years, int year) {
        int index = years.stream().sorted(java.util.Comparator.reverseOrder()).toList().indexOf(year);
        return COLORS[Math.floorMod(index, COLORS.length)];
    }
    public String comparisonLabel(AnnualComparisonResponse data) {
        return data.request().getComparisonYear() == null ? "단일 연도 조회 · 증감 비교 없음"
                : "증감 기준: " + data.request().getBaseYear() + "년 − " + data.request().getComparisonYear() + "년";
    }
    public record ReportPanel(AnnualComparisonResponse data, String title, boolean compare, boolean hasData, String chart) {}
    /** Print in readable year blocks; never squeeze ten years into a single A4 table. */
    public List<ReportPanel> reportPanels(AnnualComparisonResponse data) {
        List<ReportPanel> panels = new ArrayList<>();
        var years = data.request().getYears();
        for (int start = 0; start < years.size(); start += 3) {
            List<Integer> block = List.copyOf(years.subList(start, Math.min(start + 3, years.size())));
            List<Integer> indices = block.stream().map(years::indexOf).toList();
            boolean compare = data.request().getComparisonYear() != null && block.contains(data.request().getBaseYear()) && block.contains(data.request().getComparisonYear());
            var request = data.request().copy(); request.setYears(block);
            var totals = indices.stream().map(data.totals()::get).toList();
            var months = data.months().stream().map(m -> new AnnualComparisonResponse.Month(m.month(), indices.stream().map(m.values()::get).toList(), m.change())).toList();
            var rows = data.rows().stream().map(r -> new AnnualComparisonResponse.Row(r.group(), indices.stream().map(r.values()::get).toList(), r.change())).toList();
            var section = new AnnualComparisonResponse(data.snapshotId(), data.domain(), data.title(), data.generatedAt(), request, data.metric(), data.firstRecordedDate(), totals, data.totalChange(), months, rows, List.of(), data.totalRows(), 0, data.size(), data.scopes(), data.warnings());
            String title = "연도 묶음 " + (panels.size() + 1) + " / " + ((years.size() + 2) / 3) + " · " + String.join(" · ", block.stream().map(y -> y + "년").toList());
            panels.add(new ReportPanel(section, title, compare, totals.stream().anyMatch(v -> v.value() != null), chartSvg(section, years)));
        }
        return List.copyOf(panels);
    }
    public static String state(String state) {
        return switch (state) {
            case "NO_DATA" -> "자료 없음"; case "PARTIAL_DATA" -> "등록 자료 일부";
            case "PARTIAL_PERIOD" -> "일부 기간"; case "FUTURE" -> "미도래";
            case "EXCLUDED" -> "범위 밖"; case "NO_PERIOD" -> "비교 기간 없음";
            case "NEW" -> "신규"; case "ZERO" -> "—";
            case "NEGATIVE_BASE" -> "비교값 음수"; case "NEGATIVE" -> "음수 변동";
            case "UNEQUAL_PERIOD" -> "기간 다름"; case "UNAVAILABLE" -> "비교 불가";
            case "NO_COMPARISON" -> "비교 연도 없음"; default -> "";
        };
    }
    public static String valueText(YearValue value) {
        return value.value() == null ? state(value.state()) : String.format(Locale.KOREA, "%,d", value.value());
    }
    public static String changeText(Change change) {
        return change.percent() == null ? state(change.state()) : change.percent().toPlainString() + "%";
    }
    public byte[] excel(AnnualComparisonResponse data) {
        org.apache.poi.xssf.streaming.SXSSFWorkbook book = new org.apache.poi.xssf.streaming.SXSSFWorkbook(100);
        book.setCompressTempFiles(true);
        try (book; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            CellStyle title = style(book, true, true), heading = style(book, true, false), text = style(book, false, false);
            Sheet summary = sheet(book, "연간 요약", data.title(), data, title);
            row(summary, 4, heading, "연도", "조회 시작", "조회 종료", data.metric().label() + " (" + data.metric().unit() + ")", "자료 상태", "원본 건수");
            int index = 5;
            for (YearValue year : data.totals()) row(summary, index++, text, year.year() + "년", year.fromDate(), year.toDate(), year.value() == null ? state(year.state()) : year.value(), state(year.state()), year.records());
            row(summary, index + 1, text, comparisonLabel(data), data.totalChange().difference(), "증감률", changeText(data.totalChange()));
            row(summary, index + 3, text, "최초 등록일", data.firstRecordedDate(), "집계 시각", data.generatedAt());
            Sheet monthly = sheet(book, "월별 비교", data.title() + " · 월별", data, title);
            List<Object> headers = headers(data, "월"); row(monthly, 4, heading, headers.toArray());
            index = 5;
            for (var month : data.months()) row(monthly, index++, text, comparison(month.month() + "월", month.values(), month.change()).toArray());
            row(monthly, index, heading, comparison("기간 전체 합계", data.totals(), data.totalChange()).toArray());
            Sheet groups = sheet(book, "대상별 비교", data.title() + " · 대상별 전체", data, title);
            row(groups, 4, heading, headers(data, "비교 대상").toArray()); index = 5;
            for (var group : data.rows()) row(groups, index++, text, comparison(group.group().label(), group.values(), group.change()).toArray());
            row(groups, index, heading, comparison("범위 전체 합계 · 고유값은 별도 집계", data.totals(), data.totalChange()).toArray());
            Sheet conditions = sheet(book, "조회 조건·기준", "조회 조건 및 집계 기준", data, title);
            int n = 4;
            row(conditions, n++, heading, "항목", "내용");
            for (Condition condition : conditions(data)) row(conditions, n++, text, condition.label(), condition.value());
            for (String warning : data.warnings()) row(conditions, n++, text, "안내", warning);
            for (Sheet sheet : book) {
                sheet.createFreezePane(1, 5); sheet.setRepeatingRows(new CellRangeAddress(4, 4, -1, -1));
                sheet.getPrintSetup().setPaperSize(org.apache.poi.ss.usermodel.PrintSetup.A4_PAPERSIZE);
                sheet.getPrintSetup().setFitWidth((short) 1); sheet.getPrintSetup().setFitHeight((short) 0); sheet.setFitToPage(true);
                sheet.getFooter().setRight("&P / &N");
                boolean comparison = sheet == monthly || sheet == groups;
                int columns = comparison ? 3 + data.request().getYears().size() * 2 : sheet == summary ? 6 : 2;
                sheet.setColumnWidth(0, 36 * 256);
                for (int col = 1; col < columns; col++) sheet.setColumnWidth(col, 19 * 256);
                if (comparison) {
                    for (int col = 2; col <= data.request().getYears().size() * 2; col += 2) sheet.setColumnHidden(col, true);
                    sheet.setRepeatingColumns(new CellRangeAddress(-1, -1, 0, 0));
                    int last = sheet == monthly ? 16 : 4 + data.rows().size();
                    if (last >= 5) sheet.setAutoFilter(new CellRangeAddress(4, last, 0, columns - 1));
                    sheet.getPrintSetup().setLandscape(data.request().getYears().size() > 3);
                    if(data.request().getYears().size()>3){sheet.setFitToPage(false);sheet.getPrintSetup().setScale((short)85);for(int year=3;year<data.request().getYears().size();year+=3)sheet.setColumnBreak(year*2);}
                }
            }
            conditions.setColumnWidth(1, 100 * 256);
            Sheet graph=book.createSheet("월별그래프");graph.createRow(0).createCell(0).setCellValue(data.title()+" · 월별 비교");graph.createRow(1).createCell(0).setCellValue(data.generatedAt());
            for(int c=0;c<12;c++)graph.setColumnWidth(c,12*256);graph.getPrintSetup().setPaperSize(org.apache.poi.ss.usermodel.PrintSetup.A4_PAPERSIZE);graph.getPrintSetup().setLandscape(true);graph.getPrintSetup().setFitWidth((short)1);graph.getPrintSetup().setFitHeight((short)1);graph.setFitToPage(true);
            addMonthlyChart(monthly, book.getXSSFWorkbook().getSheet(graph.getSheetName()), data);
            book.write(bytes); return bytes.toByteArray();
        } catch (IOException e) { throw new IllegalStateException("연간 비교 엑셀을 생성하지 못했습니다.", e); }
        finally { book.dispose(); }
    }
    private void addMonthlyChart(Sheet sheet, org.apache.poi.xssf.usermodel.XSSFSheet graphSheet, AnnualComparisonResponse data) {
        var drawing = graphSheet.createDrawingPatriarch();
        var chart = drawing.createChart(drawing.createAnchor(0, 0, 0, 0, 0, 3, 12, 31));
        chart.setTitleText(data.metric().label() + " · 월별 비교 (" + data.metric().unit() + ")");
        chart.setTitleOverlay(false);
        chart.getOrAddLegend().setPosition(org.apache.poi.xddf.usermodel.chart.LegendPosition.BOTTOM);
        chart.displayBlanksAs(org.apache.poi.xddf.usermodel.chart.DisplayBlanks.GAP);
        var x = chart.createCategoryAxis(org.apache.poi.xddf.usermodel.chart.AxisPosition.BOTTOM);
        var y = chart.createValueAxis(org.apache.poi.xddf.usermodel.chart.AxisPosition.LEFT);
        y.setNumberFormat("#,##0");
        var lines = chart.createData(org.apache.poi.xddf.usermodel.chart.ChartTypes.LINE, x, y);
        var labels = org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory.fromArray(data.months().stream().map(m -> m.month() + "월").toArray(String[]::new), "'월별 비교'!$A$6:$A$17", 0);
        
        for (int i = 0; i < data.request().getYears().size(); i++) {
            int column = 1 + i * 2;
            int yearIndex = i;
            Double[] points = data.months().stream().map(m -> m.values().get(yearIndex).value()).map(v -> v == null ? null : v.doubleValue()).toArray(Double[]::new);
            String cellColumn = org.apache.poi.ss.util.CellReference.convertNumToColString(column);
            var values = org.apache.poi.xddf.usermodel.chart.XDDFDataSourcesFactory.fromArray(points, "'월별 비교'!$" + cellColumn + "$6:$" + cellColumn + "$17", column);
            var series = lines.addSeries(labels, values); series.setTitle(data.request().getYears().get(i) + "년");
            var fill = new org.apache.poi.xddf.usermodel.XDDFSolidFillProperties(org.apache.poi.xddf.usermodel.XDDFColor.from(java.util.HexFormat.of().parseHex(yearColor(data.request().getYears(), data.request().getYears().get(i)).substring(1))));
            var shape = new org.apache.poi.xddf.usermodel.XDDFShapeProperties();
            var line = new org.apache.poi.xddf.usermodel.XDDFLineProperties(); line.setFillProperties(fill); line.setWidth(2.0);
            shape.setLineProperties(line); series.setShapeProperties(shape);
        }
        chart.plot(lines);

    }
    public record Condition(String label, String value) {}
    public List<Condition> conditions(AnnualComparisonResponse data) {
        var r = data.request(); List<Condition> values = new ArrayList<>();
        values.add(new Condition("비교 연도", String.join(", ", r.getYears().stream().map(y -> y + "년").toList())));
        values.add(new Condition("기준 연도", r.getBaseYear() + "년"));
        values.add(new Condition("증감 비교", comparisonLabel(data)));
        values.add(new Condition("표시·다운로드", "그래프에서 연도를 숨겨도 표와 다운로드는 선택한 전체 연도를 포함합니다."));
        values.add(new Condition("엑셀 자료 상태", "월별·대상별의 자료 상태 열은 접혀 있습니다. 열 숨기기 취소로 펼칠 수 있으며 연간 요약에서도 상태를 확인할 수 있습니다."));
        String period = switch (r.getPeriodMode()) {
            case "FULL_YEAR" -> "1년 전체 · 올해의 미래 기간은 제외";
            case "CLOSED_MONTHS" -> "완료된 같은 월까지";
            case "SAME_DAY" -> "오늘과 같은 일자까지";
            default -> r.getFromMonth() + "월 ~ " + r.getToMonth() + "월";
        };
        values.add(new Condition("비교 기간", period));
        if (r.getSelectedMonth() > 0) values.add(new Condition("상세 조회 월", r.getSelectedMonth() + "월 · 원래 비교 기간의 일자 범위 유지"));
        values.add(new Condition("비교 대상", dimensionLabel(r.getDimension())));
        values.add(new Condition("업체 검색", r.getCompanyKeyword().isEmpty() ? "전체" : r.getCompanyKeyword()));
        if ("SALES".equals(data.domain())) values.add(new Condition("매출 유형", r.getRecordKinds() == null ? "전체" : String.join(", ", r.getRecordKinds().stream().map(v -> switch(v) { case "PAID" -> "유상 주문"; case "RETURN" -> "0원 반품용"; case "COLLECTION" -> "회수"; default -> "기타 조정"; }).toList())));
        else {
            values.add(new Condition("AS 처리 상태", String.join(", ", r.getStatuses().stream().map(v -> "UNKNOWN".equals(v) ? "미등록" : com.dev.HiddenBATHAuto.model.task.AsStatus.labelOf(v)).toList())));
            values.add(new Condition("비용 구분", switch(r.getCharge()) { case "PAID" -> "유상"; case "ZERO" -> "무상·미정"; case "UNKNOWN" -> "확인필요"; default -> "전체"; }));
            values.add(new Condition("수납 상태", switch(r.getPayment()) { case "COLLECTED" -> "유상 수납완료"; case "UNCOLLECTED" -> "유상 미수납"; case "NOT_APPLICABLE" -> "수납 대상 아님·미정"; case "REVIEW" -> "확인필요"; default -> "전체"; }));
            values.add(new Condition("AS 담당자", "ALL".equals(r.getHandler()) ? "전체" : "UNASSIGNED".equals(r.getHandler()) ? "미지정" : "담당자 #" + r.getHandler()));
            values.add(new Condition("AS 대분류", "ALL".equals(r.getCategory()) ? "전체" : r.getCategory()));
            values.add(new Condition("선택 사유", "ALL".equals(r.getReason()) ? "전체" : r.getReason()));
        }
        for (var scope : data.scopes()) values.add(new Condition("상세 범위 · " + dimensionLabel(scope.dimension()), scope.label()));
        values.add(new Condition("지표 기준", data.metric().help()));
        return List.copyOf(values);
    }
    private String dimensionLabel(String value) {
        return switch (value) { case "COMPANY" -> "업체"; case "CATEGORY" -> "대분류"; case "SERIES" -> "시리즈"; case "PRODUCT" -> "제품"; case "COLOR" -> "색상"; case "REASON" -> "선택 사유"; case "HANDLER" -> "AS 담당자"; default -> value; };
    }
    private List<Object> headers(AnnualComparisonResponse data, String first) {
        List<Object> headers = new ArrayList<>(); headers.add(first);
        for (int year : data.request().getYears()) { headers.add(year + "년 " + data.metric().unit() + (year == data.request().getBaseYear() ? " · 기준" : java.util.Objects.equals(year, data.request().getComparisonYear()) ? " · 비교" : "")); headers.add(year + "년 자료 상태"); }
        headers.add("증감"); headers.add("증감률 · " + comparisonLabel(data)); return headers;
    }
    private List<Object> comparison(String label, List<YearValue> values, Change change) {
        List<Object> cells = new ArrayList<>(); cells.add(label);
        for (YearValue value : values) { cells.add(value.value() == null ? state(value.state()) : value.value()); cells.add(state(value.state())); }
        cells.add(change.difference()); cells.add(changeText(change)); return cells;
    }
    private Sheet sheet(Workbook book, String name, String title, AnnualComparisonResponse data, CellStyle titleStyle) {
        Sheet sheet = book.createSheet(name); row(sheet, 0, titleStyle, title);
        int lastColumn = "조회 조건·기준".equals(name) ? 1 : "연간 요약".equals(name) ? 5 : 2 + data.request().getYears().size() * 2;
        for (int i = 0; i < 3; i++) sheet.addMergedRegion(new CellRangeAddress(i, i, 0, lastColumn));
        row(sheet, 1, titleStyle, "지표: " + data.metric().label() + " (" + data.metric().unit() + ") · " + data.generatedAt());
        row(sheet, 2, titleStyle, data.scopes().isEmpty() ? "전체 조회 범위" : String.join(" → ", data.scopes().stream().map(s -> s.label()).toList()));
        return sheet;
    }
    private CellStyle style(Workbook book, boolean bold, boolean title) {
        Font font = book.createFont(); font.setFontName("맑은 고딕"); font.setFontHeightInPoints((short) (title ? 15 : 11)); font.setBold(bold);
        CellStyle style = book.createCellStyle(); style.setFont(font); style.setWrapText(true);
        style.setDataFormat(book.createDataFormat().getFormat("#,##0;[Red]-#,##0"));
        style.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.TOP);
        if (bold) { style.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex()); style.setFillPattern(FillPatternType.SOLID_FOREGROUND); }
        style.setBorderBottom(BorderStyle.THIN); return style;
    }
    private void row(Sheet sheet, int index, CellStyle style, Object... values) {
        Row row = sheet.createRow(index);
        int height = index < 3 ? 30 : 36;
        if ("조회 조건·기준".equals(sheet.getSheetName()) && values.length > 1 && values[1] != null)
            height = Math.max(height, 18 * ((values[1].toString().length() + 52) / 53));
        if ("대상별 비교".equals(sheet.getSheetName()) && index >= 5 && values.length > 0 && values[0] != null)
            height = Math.max(height, 16 * ((values[0].toString().length() + 17) / 18));
        if (values.length > 12 && index == 4) height = 54;
        row.setHeightInPoints(Math.min(height, 400));
        for (int col = 0; col < values.length; col++) {
            Cell cell = row.createCell(col); cell.setCellStyle(style); Object value = values[col];
            if (value instanceof Number number && Math.abs(number.doubleValue()) < 1_000_000_000_000_000d) cell.setCellValue(number.doubleValue());
            else cell.setCellValue(value == null ? "—" : value.toString());
        }
    }
    /** A self-contained report chart; no CDN, canvas or browser screenshot is required. */
    public String chartSvg(AnnualComparisonResponse data) {
        return chartSvg(data, data.request().getYears());
    }
    private String chartSvg(AnnualComparisonResponse data, List<Integer> allYears) {
        double min = 0, max = 0;
        for (var month : data.months()) for (var value : month.values()) if (value.value() != null) { min = Math.min(min, value.value()); max = Math.max(max, value.value()); }
        if (max == min) max = min + 1;
        double span = max - min, baseY = 200 - (0 - min) / span * 155;
        List<Integer> years = data.request().getYears();
        double barWidth = Math.min(12, 43.0 / years.size());
        StringBuilder svg = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 740 " + (years.size() > 5 ? 270 : 250) + "\" role=\"img\" aria-label=\"연도별 월별 비교\"><rect width=\"740\" height=\"270\" fill=\"white\"/>");
        svg.append(String.format(Locale.ROOT, "<line x1=\"30\" x2=\"725\" y1=\"%.2f\" y2=\"%.2f\" stroke=\"#94a3b8\"/>", baseY, baseY));
        for (int i = 0; i < data.months().size(); i++) {
            var month = data.months().get(i); double x = 38 + i * 57;
            for (int y = 0; y < month.values().size(); y++) {
                var value = month.values().get(y); if (value.value() == null) continue;
                double height = Math.abs(value.value().doubleValue()) / span * 155;
                double top = value.value() >= 0 ? baseY - height : baseY;
                svg.append(String.format(Locale.ROOT, "<rect x=\"%.2f\" y=\"%.2f\" width=\"%.2f\" height=\"%.2f\" fill=\"%s\"/>", x + y * (barWidth + 1), top, barWidth, height, yearColor(allYears, years.get(y))));
            }
            svg.append("<text x=\"").append((int) (x + 16)).append("\" y=\"218\" text-anchor=\"middle\" font-size=\"12\">").append(month.month()).append("월</text>");
        }
        for (int y = 0; y < data.request().getYears().size(); y++) svg.append("<rect x=\"").append(30 + (y % 5) * 140).append("\" y=\"").append(235 + (y / 5) * 17).append("\" width=\"11\" height=\"8\" fill=\"").append(yearColor(allYears, years.get(y))).append("\"/><text x=\"").append(47 + (y % 5) * 140).append("\" y=\"").append(243 + (y / 5) * 17).append("\" font-size=\"14\">").append(data.request().getYears().get(y)).append("년</text>");
        return svg.append("</svg>").toString();
    }
}
