package com.dev.HiddenBATHAuto.orderv2;

import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.*;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2ProductionText {
    @org.springframework.beans.factory.annotation.Autowired
    private void storage(com.dev.HiddenBATHAuto.orderv2.V2Storage storage){this.db=storage.jdbc;}
    private JdbcTemplate db;
    private static final String KEY=V2ProductionText.class.getName();
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON=new com.fasterxml.jackson.databind.ObjectMapper();
    private static final class SnapshotCache {
        final Map<Long,String> notes=new HashMap<>();
        final Map<Long,String> management=new HashMap<>();
        final Map<Long,String> production=new HashMap<>();
    }
    private SnapshotCache cache(){
        var request=RequestContextHolder.getRequestAttributes();
        if(request==null)return new SnapshotCache();
        if(request.getAttribute(KEY,0)==null)request.setAttribute(KEY,new SnapshotCache(),0);
        return (SnapshotCache)request.getAttribute(KEY,0);
    }
    public Map<Long,String> load(List<Order> orders) {
        return load(orders,cache());
    }
    private Map<Long,String> load(List<Order> orders,SnapshotCache stored) {
        var c=stored.notes;
        if(orders==null)return c;
        var ids=orders.stream().filter(Objects::nonNull).map(Order::getId).filter(Objects::nonNull)
            .filter(k->!c.containsKey(k)).distinct().toList();
        for(int i=0;i<ids.size();i+=500){
            var part=ids.subList(i,Math.min(ids.size(),i+500));
            part.forEach(id->c.put(id,null));
            db.query("select order_id,production_text,selection_json from tb_v2_bill where order_id in ("+
                String.join(",",Collections.nCopies(part.size(),"?"))+")",
                (org.springframework.jdbc.core.RowCallbackHandler) r->{
                    long id=r.getLong(1);
                    c.put(id,r.getString(2));
                    if(r.getString(2)==null)return;
                    try {
                        var data=JSON.readTree(Objects.toString(r.getString(3),"{}"));
                        var prod=data.path("_productionFields");
                        var admin=data.path("_managementFields");
                        if(prod.isObject())stored.production.put(id,prod.toString());
                        if(admin.isObject())stored.management.put(id,admin.toString());
                    } catch(java.io.IOException ex){
                        // Missing projections never fall back to hidden customer fields.
                        stored.production.put(id,"{}");
                        stored.management.put(id,"{}");
                    }
                },part.toArray());
        }
        return c;
    }
    public String summary(Order o){
        if(o==null||o.getId()==null)return null;
        return load(List.of(o)).get(o.getId());
    }
    private String fields(Order order,boolean production){
        if(order==null || order.getOrderItem()==null)return null;
        var stored=cache();
        if(load(List.of(order),stored).get(order.getId())==null)return order.getOrderItem().getOptionJson();
        return (production?stored.production:stored.management).getOrDefault(order.getId(),"{}");
    }
    public String managementJson(Order o){return fields(o,false);}
    public String productionJson(Order o){return fields(o,true);}
    public void loadIndexes(List<com.dev.HiddenBATHAuto.orderv2.model.task.DeliveryOrderIndex> indexes){
        if(indexes!=null)load(indexes.stream().filter(Objects::nonNull).map(i->i.getOrder()).toList());
    }
    public String memo(Order o){
        String v=summary(o);
        return v==null?o.getAdminMemo():v;
    }
}
