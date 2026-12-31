package com.dev.HiddenBATHAuto.orderv2;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import com.dev.HiddenBATHAuto.dto.productmaster.ProductStudioDtos.*;

import com.dev.HiddenBATHAuto.service.productmaster.ProductStorefrontService;
import com.dev.HiddenBATHAuto.service.productmaster.ProductDiagramEngine;
import com.dev.HiddenBATHAuto.storefront.checkout.V2StorePreviewService;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2OrderOptions {
    private final com.dev.HiddenBATHAuto.orderv2.V2OrderAssets answerFiles;
    private final V2StorePreviewService catalog;

    private final ProductStorefrontService storefront;

    public record Snapshot(Map<String,String> optionJson, String adminMemo, String production, String customer,
            Map<String,String> productionFields, Map<String,String> managementFields) {}
    public record Preview(String name, String summary) {}
    record Entry(Long group, Labels question, Labels value) {}
    private enum Role {
        MANAGEMENT("management",Labels::management),
        PRODUCTION("production",Labels::production),
        CUSTOMER("customer",Labels::customer);
        final String name;
        final Function<Labels,String> read;
        Role(String name,Function<Labels,String> read){this.name=name;this.read=read;}
        String text(Labels labels) {
            String local=read.apply(labels);
            return Objects.toString(local==null || local.isBlank()?labels.customer():local,"").strip();
        }
    }

    private static String single(String text) { return text.replaceAll("(?U)\\s+"," ").strip(); }

    // Never parse a concatenated memo to recover fields. Answers can contain separators.
    private static Map<String,String> fields(List<Entry> entries,List<SummaryOption> settings,Role role) {
        var hidden=new HashSet<Long>();
        for(var rule:settings) if(role.name.equals(rule.role()) && !rule.visible())hidden.add(rule.groupId());
        var result=new LinkedHashMap<String,String>();
        for(Entry e:entries){
            if(hidden.contains(e.group()))continue;
            String key=role.text(e.question()), value=single(role.text(e.value()));
            if(value.isBlank() || key.isBlank())continue;
            String label=key;
            for(int i=2;result.containsKey(label);i++)label=key+" ("+i+")";
            result.put(label,value);
        }
        return Collections.unmodifiableMap(result);
    }

    private static String summary(List<Entry> entries,List<SummaryOption> settings,Role role) {
        Map<Long,List<String>> groups=new LinkedHashMap<>();
        List<String> original=new ArrayList<>();
        for (Entry e:entries) {
            String value=single(role.text(e.value()));
            if (value.isEmpty()) continue;
            String line=single(role.text(e.question()))+" · "+value;
            original.add(line);
            groups.computeIfAbsent(e.group(),k->new ArrayList<>()).add(line);
        }
        List<String> lines=new ArrayList<>();
        boolean configured=false;
        for (SummaryOption rule:settings) if (role.name.equals(rule.role())) {
            configured=true;
            List<String> group=groups.remove(rule.groupId());
            if (group!=null && rule.visible()) lines.addAll(group);
        }
        groups.values().forEach(lines::addAll);
        return String.join(" | ",configured?lines:original);
    }

    static Snapshot assemble(List<Entry> entries,List<SummaryOption> settings) {
        var values=new LinkedHashMap<String,String>();
        for (Entry e:entries) {
            String label=Role.CUSTOMER.text(e.question()),value=Role.CUSTOMER.text(e.value());
            if (value.isEmpty()) continue;
            if (label.isBlank()) throw new IllegalArgumentException("질문 이름이 없습니다.");
            String key=label;
            for (int n=2;values.containsKey(key);n++) key=label+" ("+n+")";
            values.put(key,value);
        }
        return new Snapshot(Collections.unmodifiableMap(values),summary(entries,settings,Role.MANAGEMENT),
            summary(entries,settings,Role.PRODUCTION),summary(entries,settings,Role.CUSTOMER),
            fields(entries,settings,Role.PRODUCTION),fields(entries,settings,Role.MANAGEMENT));
    }

    private static Labels literal(String s){return new Labels(s,s,s);}
    private static String fieldValue(Object raw,String unit) {
        if (raw instanceof List<?> files) return files.isEmpty()?"":files.size()+"개 파일";
        String v=raw instanceof BigDecimal number?number.stripTrailingZeros().toPlainString():Objects.toString(raw,"").strip();
        return v.isEmpty()?"":v+Objects.toString(unit,"");
    }

    private static String answer(Question q, Answer a,Role role) {
        List<String> values=new ArrayList<>();
        if (a.choices()!=null) for (var choice:q.choices())
            if (a.choices().contains(choice.key())) values.add(role.text(choice.labels()));
        if (a.fields()!=null) for (var field:q.fields()) {
            var raw=a.fields().get(field.key());
            if (raw==null) continue;
            String detail=ProductDiagramEngine.countText(a.diagram(),field.key());
            String v=detail==null?fieldValue(raw,field.unit()):detail;
            if (!v.isBlank()) values.add(role.text(field.labels())+" "+v);
        }
        if (role!=Role.CUSTOMER && a.diagram()!=null) values.add(ProductDiagramEngine.workText(a.diagram()));
        return String.join(" / ",values);
    }

    // Keep the complete answer map and internal labels on the server.
    @Transactional(transactionManager="v2Tx", readOnly=true)
    public Preview preview(long company,V2StorePreviewService.Item previous) {
        var item=catalog.check(previous,company,false);
        return new Preview(item.name(),snapshot(company,item).customer());
    }

    Snapshot snapshot(long company,V2StorePreviewService.Item item) {
        var selection=item.selection();
        var product=catalog.orderable(selection.productId(),company);
        List<Entry> entries=new ArrayList<>();
        if (product.nonStandard()) {
            var result=answerFiles.evaluateCustomerVerified(product.id(),selection.answers(),catalog.actor(company));
            if (!result.complete()) throw new IllegalArgumentException("비규격 답변을 확인해 주세요.");
            for (var state:result.questions()) {
                var q=state.question();
                var a=state.answer();
                if (a==null || !state.errors().isEmpty() ||
                        !(q.fixed() || state.visible() && selection.answers().containsKey(q.key()))) continue;
                entries.add(new Entry(q.groupId(),q.labels(),new Labels(answer(q,a,Role.CUSTOMER),
                        answer(q,a,Role.PRODUCTION),answer(q,a,Role.MANAGEMENT))));
            }
        } else {
            var config=storefront.configure(selection.seriesId(),selection.options(),true,company);
            if (!config.complete() || config.products().stream().noneMatch(p->product.id().equals(p.id())))
                throw new IllegalArgumentException("규격 구성이 변경되었습니다.");
            for (var group:product.orderQuestions()) {
                var a=selection.answers().get(group.key());
                if (a==null || a.fields()==null) continue;
                for (var field:group.fields()) {
                    String v=fieldValue(a.fields().get(field.key()),field.unit());
                    if (!v.isEmpty()) entries.add(new Entry(group.id(),field.labels(),literal(v)));
                }
            }
            for (var row:config.display()) if (row.answer()!=null)
                entries.add(new Entry(row.groupId(),row.group(),row.answer()));
        }
        return assemble(entries,product.summaryOptions());
    }
}
