package com.dev.HiddenBATHAuto.service.analytics;

import java.io.ByteArrayOutputStream;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dev.HiddenBATHAuto.dto.analytics.*;

/** Separate bounded, owner-scoped export snapshots. Never replaces annual main-page snapshots. */
@Service
public class ExploreExportService {
    private final ObjectMapper mapper;
    private final Clock clock;
    private final LinkedHashMap<String, Saved> saved = new LinkedHashMap<>();
    private static final long MAX_CELLS=1_000_000, SAFE_INTEGER=9_007_199_254_740_991L;
    public record Column(String label,String unit) {}
    public record Line(String label,List<Object> values) {}
    public record Saved(long owner,String domain,String title,String generated,List<Column> columns,
                        List<Line> rows,List<Object> totals,String conditions,boolean annual,Instant expires) {
        long weight(){return Math.max(1,columns.size())*(long)(rows.size()+1);}
    }
    @org.springframework.beans.factory.annotation.Autowired
    public ExploreExportService(ObjectMapper mapper){this(mapper,Clock.systemUTC());}
    ExploreExportService(ObjectMapper mapper,Clock clock){this.mapper=mapper;this.clock=clock;}
    private static ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
    private static List<Object> values(List<?> v){return Collections.unmodifiableList(new ArrayList<>(v));}
    public Map<String,Object> period(long owner,String domain,PeriodExploreDtos.Result data,Object source){
        var columns=data.metrics().stream().map(m->new Column(m.label(),m.unit())).toList();
        var rows=data.rows().stream().map(r->new Line(r.label(),values(data.metrics().stream().map(m->r.values().get(m.key())).toList()))).toList();
        var totals=values(data.metrics().stream().map(m->data.totals().get(m.key())).toList());
        return retain(owner,domain,data,data.title(),columns,rows,totals,periodConditions(source),false);
    }
    public Map<String,Object> annual(long owner,String domain,AnnualComparisonResponse data){
        var columns=data.request().getYears().stream().map(y->new Column(y+"년 · "+data.metric().label(),data.metric().unit())).toList();
        var rows=data.rows().stream().map(r->new Line(r.group().label(),yearValues(r.values()))).toList();
        return retain(owner,domain,data,data.title(),columns,rows,yearValues(data.totals()),new AnnualComparisonExportService().conditions(data).stream().filter(c->!java.util.Set.of("엑셀 자료 상태","표시·다운로드").contains(c.label())).map(c->c.label()+": "+c.value()).collect(java.util.stream.Collectors.joining("\n"))+"\n표시·다운로드: 검색·체크·페이지와 무관한 조회 전체를 포함합니다. 일부 자료의 상태는 값 옆에 표시하며 자료 없음과 실제 0을 구분합니다.",true);
    }
    private static String label(Object value){
        if(value==null)return "제한 없음";
        return switch(String.valueOf(value)){case "ALL"->"전체";case "NONE"->"항목별 비교";case "PRODUCT"->"제품별";case "COMPANY"->"업체별";case "PERIOD"->"기간별";case "CATEGORY","SORT"->"대분류";case "SERIES"->"시리즈";case "COLOR"->"색상";case "DAY"->"일별";case "WEEK"->"주별";case "MONTH"->"월별";case "PAID"->"유상";case "RETURN"->"0원 반품용";case "COLLECTION"->"회수";case "ADJUSTMENT"->"기타 조정";case "REQUESTED"->"요청됨";case "IN_PROGRESS"->"진행중";case "COMPLETED"->"완료";case "CANCELED"->"취소";case "UNKNOWN"->"미등록·확인필요";case "COLLECTED"->"수납완료";case "UNCOLLECTED"->"미수납";case "ZERO"->"무상·미정";case "UNASSIGNED"->"미지정";default->String.valueOf(value);};
    }
    private static String list(List<?> values){return values==null||values.isEmpty()?"전체":values.stream().map(ExploreExportService::label).collect(java.util.stream.Collectors.joining(" / "));}
    private static void condition(StringBuilder b,String name,Object value){if(value!=null&&!String.valueOf(value).isBlank())b.append(name).append(": ").append(label(value)).append('\n');}
    private static String periodConditions(Object input){
        var b=new StringBuilder();
        if(input instanceof PeriodExploreDtos.Sales x){
            var d=x.source();var q=d.getQuery();condition(b,"발주 시작일",q.getFromDate()==null?"제한 없음":q.getFromDate());condition(b,"발주 종료일",q.getToDate()==null?"제한 없음":q.getToDate());condition(b,"행 기준",q.getPrimaryY());condition(b,"기간 묶기",q.getTimeGrouping());condition(b,"조회 검색어",q.getKeyword());condition(b,"주문 유형",list(q.getRecordKinds()));
            if(q.getPrimaryY()==AnalyticsQueryRequest.PrimaryY.PRODUCT&&q.getProductBreakdown()!=null){var p=q.getProductBreakdown();condition(b,"포함 제품",(p.isIncludeStandard()?"규격 ":"")+(p.isIncludeNonStandard()?"비규격":""));condition(b,"규격 분류 단계",p.getStandardLevel());condition(b,"비규격 분류 단계",p.getNonStandardLevel());}
            if(q.getPrimaryY()!=AnalyticsQueryRequest.PrimaryY.PRODUCT&&q.getAddressFilter()!=null){var a=q.getAddressFilter();condition(b,"업체 지역",java.util.stream.Stream.of(a.getProvince(),a.getCity(),a.getDistrict()).filter(Objects::nonNull).collect(java.util.stream.Collectors.joining(" ")));}
            if(q.getPrimaryY()!=AnalyticsQueryRequest.PrimaryY.PRODUCT&&q.getHourRanges()!=null)condition(b,"시간대",q.getHourRanges().stream().map(h->h.getStartHour()+"시~"+h.getEndHour()+"시").collect(java.util.stream.Collectors.joining(" / ")));
            condition(b,"배송수단",q.getDeliveryMethod());condition(b,"배송 담당자",q.getDeliveryHandler());condition(b,"상세 종류",d.getKind());condition(b,"상세 검색어",d.getKeyword());condition(b,"상세 발주일",d.getDay());
            if(d.getScope()!=null){var scope=d.getScope();condition(b,"선택 행 기준",scope.getMode());condition(b,"선택 월·구간",scope.getPeriod());condition(b,"선택 경로",scope.getPath()==null?null:String.join(" / ",scope.getPath()));condition(b,"선택 업체 번호",scope.getCompanyId());condition(b,"선택 배송수단",scope.getDeliveryMethod());condition(b,"선택 배송 담당자",scope.getDeliveryHandler());if(scope.getStandard()!=null)condition(b,"선택 제품 구분",scope.getStandard()?"규격":"비규격");}
            condition(b,"상세 비교 대분류",x.category());if(x.standard()!=null)condition(b,"비교 제품 구분",x.standard()?"규격":"비규격");
        }else if(input instanceof PeriodExploreDtos.As x){
            var d=x.source();var q=d.getQuery();condition(b,"신청 시작일",q.getFromDate()==null?"제한 없음":q.getFromDate());condition(b,"신청 종료일",q.getToDate()==null?"제한 없음":q.getToDate());condition(b,"기간 묶기",q.getTimeGrouping());condition(b,"선택 월·구간",d.getPeriod());condition(b,"선택 행",list(d.getGroupValues()));condition(b,"업체 검색",q.getCompanyKeyword());condition(b,"대분류 필터",q.getCategory());condition(b,"사유 필터",q.getReason());condition(b,"처리 상태",list(q.getStatuses()));condition(b,"비용 구분",q.getCharge());condition(b,"수납 상태",q.getPayment());condition(b,"담당자",q.getHandler());condition(b,"상세 처리 구분",d.getKind());condition(b,"사례 비교 대분류",x.category());
        }else return String.valueOf(input);
        b.append("집계 기준: 기존 매출·AS 집계 규칙을 적용합니다. 고유 현장건수는 분류별 값을 합산하지 않고 전체 원자료로 계산합니다.\n");return b.toString();
    }
    private static List<Object> yearValues(List<AnnualComparisonResponse.YearValue> years){
        years.forEach(y->checkNumber(y.value()));
        return values(years.stream().map(y->y.value()==null?(Object)AnnualComparisonExportService.state(y.state()):
            "OK".equals(y.state())?(Object)y.value():y.value()+" ("+AnnualComparisonExportService.state(y.state())+")").toList());
    }
    private Map<String,Object> retain(long owner,String domain,Object data,String title,List<Column> columns,List<Line> rows,List<Object> totals,Object conditions,boolean annual){
        if(owner<1)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"로그인 후 이용해 주세요.");
        if(rows.size()>50000||columns.size()>64||(long)(rows.size()+1)*columns.size()>MAX_CELLS)throw bad("상세 비교가 너무 큽니다. 기간·대상을 좁혀 주세요. 일부만 잘라서 제공하지 않습니다.");
        for(var row:rows)for(var v:row.values())checkNumber(v);for(var v:totals)checkNumber(v);
        String context;try{context=conditions instanceof String text?text:mapper.writerWithDefaultPrettyPrinter().writeValueAsString(conditions);}catch(Exception e){throw new IllegalStateException(e);}
        String generated=ZonedDateTime.now(clock).withZoneSameInstant(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'KST'"));
        var snapshot=new Saved(owner,domain,title,generated,List.copyOf(columns),List.copyOf(rows),totals,context,annual,clock.instant().plusSeconds(900));
        String token=UUID.randomUUID().toString();
        synchronized(saved){
            prune();var owned=saved.entrySet().stream().filter(e->e.getValue().owner()==owner).map(Map.Entry::getKey).toList();
            for(int i=0;i<=owned.size()-4;i++)saved.remove(owned.get(i));
            while(!saved.isEmpty()&&(saved.size()>=32||saved.values().stream().mapToLong(Saved::weight).sum()+snapshot.weight()>MAX_CELLS))saved.remove(saved.keySet().iterator().next());
            saved.put(token,snapshot);
        }
        Map<String,Object> response=mapper.convertValue(data,new TypeReference<LinkedHashMap<String,Object>>(){});
        response.put("exportToken",token);response.put("exportGeneratedAt",generated);return response;
    }
    private static void checkNumber(Object value){if(value instanceof Long n&&(n>SAFE_INTEGER||n< -SAFE_INTEGER))throw bad("집계값이 화면에서 정확히 표현할 수 있는 범위를 넘었습니다. 기간이나 대상을 좁혀 주세요.");}
    private void prune(){saved.values().removeIf(s->!clock.instant().isBefore(s.expires()));}
    public Saved get(long owner,String domain,String token){synchronized(saved){prune();var s=saved.get(token);if(s==null||s.owner()!=owner||!s.domain().equals(domain))throw new ResponseStatusException(HttpStatus.GONE,"상세 결과가 만료되었거나 현재 계정의 결과가 아닙니다. 상세 창의 새로 조회를 누른 뒤 다운로드해 주세요.");return s;}}
    public Saved ordered(Saved s,int metric){
        if(metric<0||metric>=s.columns().size())throw bad("내보낼 지표를 확인해 주세요.");
        if(s.annual())return s;
        var collator=java.text.Collator.getInstance(Locale.KOREAN);
        var rows=s.rows().stream().sorted(Comparator.<Line>comparingLong(r->r.values().get(metric) instanceof Number n?n.longValue():0L).reversed().thenComparing(Line::label,collator)).toList();
        return new Saved(s.owner(),s.domain(),s.title(),s.generated(),s.columns(),rows,s.totals(),s.conditions(),s.annual(),s.expires());
    }
    public byte[] excel(Saved s){
        var book=new SXSSFWorkbook(100);book.setCompressTempFiles(true);
        try(book;var out=new ByteArrayOutputStream()){
            var heading=book.createCellStyle();var font=book.createFont();font.setBold(true);heading.setFont(font);heading.setWrapText(true);heading.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            var number=book.createCellStyle();number.setDataFormat(book.createDataFormat().getFormat("#,##0;[Red]-#,##0"));
            var text=book.createCellStyle();text.setWrapText(true);text.setVerticalAlignment(VerticalAlignment.TOP);
            var info=book.createSheet("조회 범위·합계");write(info,0,List.of(s.title()),heading,number,text);write(info,1,List.of("집계 시각",s.generated()),heading,number,text);
            write(info,2,List.of("전체 대상",s.rows().size(),"분할 시트는 합계에 다시 더하지 않습니다."),heading,number,text);
            int n=4;for(int c=0;c<s.columns().size();c++)write(info,n++,Arrays.asList(s.columns().get(c).label()+" ("+s.columns().get(c).unit()+")",s.totals().get(c)),null,number,text);
            for(String line:s.conditions().split("\\n"))write(info,n++,List.of(line),null,number,text);
            info.setColumnWidth(0,60*256);info.setColumnWidth(1,35*256);info.setColumnWidth(2,50*256);configure(info,0);
            int block=0;
            for(int col=0;col<s.columns().size();col+=6){int lastCol=Math.min(col+6,s.columns().size());
                for(int start=0;start<Math.max(1,s.rows().size());start+=5000){int end=Math.min(start+5000,s.rows().size());var sheet=book.createSheet("비교표_"+(++block));
                    write(sheet,0,List.of(s.title()+" · "+range(start,end,s.rows().size())+" · 지표 "+(col+1)+"~"+lastCol),heading,number,text);
                    var headers=new ArrayList<Object>();headers.add("대상");for(int c=col;c<lastCol;c++)headers.add(s.columns().get(c).label()+" ("+s.columns().get(c).unit()+")");write(sheet,1,headers,heading,number,text);
                    int row=2;for(int i=start;i<end;i++){var line=s.rows().get(i);var cells=new ArrayList<Object>();cells.add(line.label());cells.addAll(line.values().subList(col,lastCol));write(sheet,row++,cells,null,number,text);}
                    sheet.createFreezePane(1,2);if(end>start)sheet.setAutoFilter(new CellRangeAddress(1,row-1,0,lastCol-col));sheet.setColumnWidth(0,48*256);for(int c=1;c<=lastCol-col;c++)sheet.setColumnWidth(c,23*256);configure(sheet,1);
                }
            }
            book.write(out);return out.toByteArray();
        }catch(java.io.IOException e){throw new IllegalStateException("상세 비교 엑셀 생성 실패",e);}finally{book.dispose();}
    }
    private static void configure(Sheet s,int header){s.setRepeatingRows(new CellRangeAddress(header,header,-1,-1));s.setRepeatingColumns(new CellRangeAddress(-1,-1,0,0));s.getPrintSetup().setPaperSize(PrintSetup.A4_PAPERSIZE);s.getPrintSetup().setLandscape(true);s.getPrintSetup().setFitWidth((short)1);s.getPrintSetup().setFitHeight((short)0);s.setFitToPage(true);s.getFooter().setRight("&P / &N");}
    private static void write(Sheet sheet,int index,List<?> values,CellStyle heading,CellStyle number,CellStyle text){
        var row=sheet.createRow(index);int lines=1;
        for(int c=0;c<values.size();c++){
            var cell=row.createCell(c);Object v=values.get(c);
            if(v instanceof Number n&&Math.abs(n.doubleValue())<1e15){cell.setCellValue(n.doubleValue());cell.setCellStyle(heading==null?number:heading);}
            else{
                String value=v==null?"자료 없음":String.valueOf(v);cell.setCellValue(value);cell.setCellStyle(heading==null?text:heading);
                int count=0;for(String part:value.split("\\n",-1)){int width=part.codePoints().map(cp->cp>=0x2e80?2:1).sum();count+=Math.max(1,(int)Math.ceil(width/(c==0?42.0:21.0)));}lines=Math.max(lines,count);
            }
        }
        row.setHeightInPoints(Math.min(409,Math.max(34,lines*14+8)));
    }
    private static String esc(Object value){return String.valueOf(value==null?"자료 없음":value).replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");}
    private static String fmt(Object value){return value instanceof Number n?String.format(Locale.KOREA,"%,d",n.longValue()):String.valueOf(value==null?"자료 없음":value);}
    private static String shortLabel(String s){int[] chars=s.codePoints().toArray();return chars.length>18?new String(chars,0,17)+"…":s;}
    public String report(Saved s,int metric){
        if(metric<0||metric>=s.columns().size())throw bad("보고서 지표를 확인해 주세요.");
        var h=new StringBuilder("<!doctype html><html lang=\"ko\" data-analytics-report=\"explore\"><head><meta charset=\"utf-8\"><title>상세 비교 보고서</title><style>@page{size:A4 portrait;margin:12mm}*{box-sizing:border-box}body{font:12px 'Malgun Gothic',sans-serif;color:#1e293b;margin:0;background:#eef2f6}.page{width:186mm;min-height:270mm;margin:12px auto;padding:6mm;background:white;break-after:page}.page:last-child{break-after:auto}h1{font-size:18px}h2{font-size:14px}p{overflow-wrap:anywhere}table{border-collapse:collapse;width:100%;table-layout:fixed}th,td{border:1px solid #cbd5e1;padding:6px;overflow-wrap:anywhere;font-size:10px}th:first-child{width:34%;text-align:left}td{text-align:right}thead,tfoot{background:#edf2fa}tr{break-inside:avoid}thead{display:table-header-group}pre{white-space:pre-wrap;overflow-wrap:anywhere;font-size:10px}svg{width:100%;height:auto}@media print{body{background:white}.page{margin:0;padding:0;min-height:0;width:auto}}</style></head><body>");
        section(h,s,"조회 범위 전체 합계");h.append("<p>표와 그래프는 전체 ").append(s.rows().size()).append("개 대상을 빠짐없이 분할합니다. 합계는 각 페이지 값을 더한 값이 아니라 원자료의 전체 집계입니다. 긴 대상명은 그래프에서 줄여 표시하며 전체 이름은 비교표에서 확인합니다.</p><table><tbody>");
        for(int c=0;c<s.columns().size();c++)h.append("<tr><th>").append(esc(s.columns().get(c).label()+" ("+s.columns().get(c).unit()+")")).append("</th><td>").append(esc(fmt(s.totals().get(c)))).append("</td></tr>");h.append("</tbody></table></section>");
        int first=s.annual()?0:metric,last=s.annual()?s.columns().size():metric+1;
        for(int c=first;c<last;c++){for(int start=0;start<s.rows().size();start+=20){int end=Math.min(start+20,s.rows().size());section(h,s,"그래프 · "+s.columns().get(c).label()+" · "+(start+1)+"~"+end+" / "+s.rows().size());graph(h,s,c,start,end);h.append("</section>");}}
        for(int col=0;col<s.columns().size();col+=3){int endCol=Math.min(col+3,s.columns().size());for(int start=0;start<Math.max(1,s.rows().size());start+=24){int end=Math.min(start+24,s.rows().size());section(h,s,"비교표 · "+range(start,end,s.rows().size())+" · 지표 "+(col+1)+"~"+endCol);h.append("<table><thead><tr><th>대상</th>");for(int c=col;c<endCol;c++)h.append("<th>").append(esc(s.columns().get(c).label()+" ("+s.columns().get(c).unit()+")")).append("</th>");h.append("</tr></thead><tbody>");for(int i=start;i<end;i++){var row=s.rows().get(i);h.append("<tr><th>").append(esc(row.label())).append("</th>");for(int c=col;c<endCol;c++)h.append("<td>").append(esc(fmt(row.values().get(c)))).append("</td>");h.append("</tr>");}h.append("</tbody></table></section>");}}
        section(h,s,"조회 조건 기록");h.append("<p>아래 조건은 서버가 저장한 조회 범위입니다. 그래프 표시 페이지나 숨김 상태로 내보낼 대상을 줄이지 않습니다.</p><pre>").append(esc(s.conditions())).append("</pre></section></body></html>");return h.toString();
    }
    private static String range(int start,int end,int total){return total==0?"0개":(start+1)+"~"+end+" / "+total+"개";}
    private static void section(StringBuilder h,Saved s,String caption){h.append("<section class=\"page\"><h1>").append(esc(s.title())).append("</h1><p>").append(esc(s.generated())).append("</p><h2>").append(esc(caption)).append("</h2>");}
    private static Double numeric(Object value){
        if(value instanceof Number n)return n.doubleValue();
        if(value instanceof String text&&text.matches("-?[0-9]+ \\(.*\\)"))return Double.valueOf(text.substring(0,text.indexOf(' ')));
        return null;
    }
    private static void graph(StringBuilder h,Saved s,int col,int from,int to){
        // A common scale across every page of this metric prevents misleading cross-page comparisons.
        double min=0,max=0;for(var row:s.rows()){Double n=numeric(row.values().get(col));if(n!=null){min=Math.min(min,n);max=Math.max(max,n);}}double range=Math.max(1,max-min),zero=245+340*(-min)/range;
        h.append("<p>단위: ").append(esc(s.columns().get(col).unit())).append(" · 모든 페이지 동일 축 (* 자료 상태는 비교표 참조) · ").append(esc(fmt((long)min))).append(" ~ ").append(esc(fmt((long)max))).append("</p><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 720 ").append(40+(to-from)*32).append("\"><line x1=\"").append(zero).append("\" x2=\"").append(zero).append("\" y1=\"0\" y2=\"").append(30+(to-from)*32).append("\" stroke=\"#94a3b8\"/>");
        for(int i=from;i<to;i++){var row=s.rows().get(i);Object value=row.values().get(col);int y=28+(i-from)*32;h.append("<g><title>").append(esc(row.label()+": "+fmt(value))).append("</title><text x=\"4\" y=\"").append(y).append("\" font-size=\"12\">").append(esc(shortLabel(row.label()))).append("</text>");Double n=numeric(value);if(n!=null){double x=245+340*(n-min)/range;h.append("<rect x=\"").append(Math.min(x,zero)).append("\" y=\"").append(y-14).append("\" width=\"").append(Math.abs(x-zero)).append("\" height=\"18\" fill=\"").append(n<0?"#dc2626":"#2563eb").append("\"/>");}h.append("<text x=\"715\" y=\"").append(y).append("\" text-anchor=\"end\" font-size=\"10\">").append(esc(n==null?fmt(value):fmt(n.longValue())+(value instanceof Number?"":" *"))).append("</text></g>");}h.append("</svg>");
    }
}
