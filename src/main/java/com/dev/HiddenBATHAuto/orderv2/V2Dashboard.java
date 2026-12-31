package com.dev.HiddenBATHAuto.orderv2;

import java.util.*;
import org.springframework.ui.Model;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Service
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Transactional(transactionManager="v2Tx",readOnly=true)
public class V2Dashboard {
    private final org.springframework.jdbc.core.JdbcTemplate db;
    public V2Dashboard(V2Storage storage){db=storage.jdbc;}
    public void customer(Model m,long co,Long task){
        var start=V2Billing.now().toLocalDate().withDayOfMonth(1).atStartOfDay();
        m.addAttribute("summary",db.queryForMap("""
            select coalesce(sum(case when occurred_at<? then diff else 0 end),0) previous_balance,
              coalesce(sum(case when occurred_at>=? and event_type='DEPOSIT' then amount else 0 end),0) received,
              coalesce(sum(case when occurred_at>=? and event_type in ('SALE','ADJUST') then amount else 0 end),0) sales,
              coalesce(sum(diff),0) balance
            from (select event_type,amount,occurred_at,case when event_type in ('OPENING','SALE','ADJUST','REFUND') then amount
                when event_type='DEPOSIT' then -amount else 0 end diff from tb_v2_ledger where company_id=?) x
            """,start,start,start,co));
        m.addAttribute("due",db.queryForMap("""
            select coalesce(sum(case when payment_kind='PRE' and pending_fee=0 then charge-paid else 0 end),0) prepaid,
            coalesce(sum(case when payment_kind='POST' and approved_at is not null then charge-paid else 0 end),0)
            +coalesce((select amount-paid from tb_v2_opening where company_id=?),0) debt
            from tb_v2_bill where company_id=? and cancelled_at is null
            """,co,co));
        m.addAttribute("payments",db.queryForList("select task_id,amount,occurred_at,event_type from tb_v2_ledger where company_id=? and event_type in ('DEPOSIT','REFUND') order by id desc limit 30",co));
        if(task!=null){
            m.addAttribute("intents",db.queryForList("select * from tb_v2_intent where company_id=? and task_id=? and state='OPEN'",co,task));
            m.addAttribute("requests",db.queryForList("select r.order_id,r.category,r.state from tb_v2_review r join tb_v2_bill b on b.order_id=r.order_id and r.company_id=b.company_id where r.company_id=? and b.task_id=? order by r.id desc",co,task));
            m.addAttribute("taskDue",db.queryForObject("select coalesce(sum(charge-paid),0) from tb_v2_bill where task_id=? and company_id=? and cancelled_at is null and pending_fee=0 and payment_kind='PRE'",Long.class,task,co));
        }
    }
    public record Line(long company,long task,String label) {}
    public void admin(Model m,List<Long> ids,List<Long> page){
        Set<Long> shown=new HashSet<>(page);
        var lines=new HashMap<Long,Line>();
        long[] total=new long[4];
        for(int i=0;i<ids.size();i+=500){
            var chunk=ids.subList(i,Math.min(i+500,ids.size()));
            db.query("select b.*,exists(select 1 from tb_v2_review r where r.order_id=b.order_id and r.state='OPEN') waiting from tb_v2_bill b where order_id in ("+
                String.join(",",Collections.nCopies(chunk.size(),"?"))+")",r->{
                long id=r.getLong("order_id"),amount=r.getLong("charge"),paid=r.getLong("paid");
                boolean pre="PRE".equals(r.getString("payment_kind")), approved=r.getTimestamp("approved_at")!=null,
                  cancelled=r.getTimestamp("cancelled_at")!=null,pending=r.getBoolean("pending_fee");
                if(!cancelled){
                    total[0]+=amount;total[1]+=approved?amount:0;total[2]+=paid;total[3]+=approved?amount-paid:0;
                }
                if(shown.contains(id))lines.put(id,new Line(r.getLong("company_id"),r.getLong("task_id"),
                    (pre?"선불 · ":"후불 · ")+(cancelled?"취소":approved?"확정":r.getBoolean("waiting")?"검토 중":pending?"운임 확인":!pre||paid==amount?"확정 가능":"입금 대기")));
            },chunk.toArray());
        }
        m.addAttribute("v2Summary",total);
        m.addAttribute("v2Lines",lines);
    }
}
