package com.dev.HiddenBATHAuto.orderv2;

import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.ui.Model;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Transactional(transactionManager="v2Tx", readOnly=true)
public class V2Accounts {
    @org.springframework.beans.factory.annotation.Autowired
    private void storage(com.dev.HiddenBATHAuto.orderv2.V2Storage storage){this.db=storage.jdbc;}
    private JdbcTemplate db;
    public void page(Model m,Long company,Long task,String search,LocalDate date,String period,int page) {
        m.addAttribute("companies",db.queryForList("""
            select c.id,c.name,coalesce(t.payment_kind,'PRE') as terms from tb_company c
            left join tb_v2_terms t on t.company_id=c.id
            where c.name like concat('%',?,'%') order by c.id desc limit 80
            """,search));
        m.addAttribute("recent",db.queryForList("""
            select b.task_id,b.company_id,c.name,sum(b.charge) as due,sum(b.paid) as paid
            from tb_v2_bill b join tb_company c on c.id=b.company_id where b.cancelled_at is null
            group by b.task_id,b.company_id,c.name order by b.task_id desc limit 20
            """));
        // Read-only reconciliation. Legacy requests never call this service.
        m.addAttribute("mismatches",db.queryForList("""
            select b.company_id,b.task_id,b.order_id,o.status,
              case when o.id is null then '발주 누락'
                   when b.cancelled_at is not null or o.status='CANCELED' then '취소 기록 불일치'
                   when b.approved_at is null or o.status='REQUESTED' then '승인 기록 불일치'
                   else '매출 확정 기록 불일치' end as reason
            from tb_v2_bill b left join tb_v2_order o on o.id=b.order_id
            where (o.id is null or o.status is null or
                 (b.cancelled_at is not null and o.status<>'CANCELED') or
                 (b.cancelled_at is null and (o.status='CANCELED'
                     or (b.approved_at is null and o.status<>'REQUESTED')
                     or (b.approved_at is not null and o.status='REQUESTED')
                     or (b.finalized_at is null and o.status in ('DELIVERY_DONE','DISPATCH_DONE'))
                     or (b.finalized_at is not null and o.status not in ('DELIVERY_DONE','DISPATCH_DONE')))))
            """+(company==null?"":" and b.company_id=? ")+ " order by b.order_id desc limit 30",
            company==null?new Object[0]:new Object[]{company}));
        if(company==null)return;
        m.addAttribute("canSelect",db.queryForObject("select allow_selection from tb_v2_policy where id=1",Integer.class)==1);
        m.addAttribute("requests",db.queryForList("select * from tb_v2_intent where company_id=? and state='OPEN' order by id desc limit 100",company));
        m.addAttribute("reviews",db.queryForList("select * from tb_v2_review where state='OPEN' and company_id=? order by id",company));
        m.addAttribute("sms",db.queryForList("select * from tb_v2_sms where company_id=? order by id desc limit 50",company));
        var info=db.queryForMap("""
            select c.name,c.id,coalesce(t.payment_kind,'PRE') as terms,coalesce(t.cycle,'MONTH') as freq
            from tb_company c left join tb_v2_terms t on c.id=t.company_id where c.id=?
            """,company);
        m.addAttribute("co",info);
        if(period==null)period=info.get("freq").toString();
        if(date==null)date=V2Billing.now().toLocalDate();
        LocalDate start=switch(period){case "DAY" -> date;case "WEEK" -> date.minusDays(date.getDayOfWeek().getValue()-1);default -> date.withDayOfMonth(1);};
        LocalDate end=switch(period){case "DAY" -> start.plusDays(1);case "WEEK" -> start.plusWeeks(1);default -> start.plusMonths(1);};
        m.addAttribute("first",start);m.addAttribute("last",end.minusDays(1));m.addAttribute("period",period);
        long prev=db.queryForObject("""
            select coalesce(sum(case when event_type in ('SALE','ADJUST','OPENING','REFUND') then amount when event_type='DEPOSIT' then -amount else 0 end),0)
            from tb_v2_ledger where company_id=? and occurred_at<?
            """,Long.class,company,start.atStartOfDay());
        var totals=db.queryForMap("""
            select coalesce(sum(case when event_type in ('SALE','ADJUST') then amount else 0 end),0) as sales,
            coalesce(sum(case when event_type in ('OPENING','REFUND') then amount else 0 end),0) as other,
            coalesce(sum(case when event_type='DEPOSIT' then amount else 0 end),0) as deposits
            from tb_v2_ledger where company_id=? and occurred_at>=? and occurred_at<?
            """,company,start.atStartOfDay(),end.atStartOfDay());
        long balance=prev+((Number)totals.get("other")).longValue()+((Number)totals.get("sales")).longValue()-((Number)totals.get("deposits")).longValue();
        m.addAttribute("prev",prev);m.addAttribute("totals",totals);m.addAttribute("balance",balance);
        // Outstanding invoices and advances coexist. A deposit reserved for another Task cannot clear an invoice.
        long debt=db.queryForObject("""
            select coalesce(sum(case
                when l.event_type='OPENING' then l.amount
                when l.event_type in ('SALE','ADJUST') and b.payment_kind='POST' then l.amount
                when l.event_type='ALLOCATE' and l.task_id is null then -l.amount
                when l.event_type='RELEASE' and l.task_id is null then l.amount
                else 0 end),0)
            from tb_v2_ledger l left join tb_v2_bill b on b.order_id=l.order_id and b.company_id=l.company_id
            where l.company_id=? and l.occurred_at<?
            """,Long.class,company,end.atStartOfDay());
        m.addAttribute("debt",debt);
        m.addAttribute("credit",debt-balance);
        m.addAttribute("expected",db.queryForObject("""
            select coalesce(sum(charge),0) from tb_v2_bill where company_id=? and approved_at<?
            and (finalized_at is null or finalized_at>=?) and cancelled_at is null
            """,Long.class,company,end.atStartOfDay(),end.atStartOfDay()));
        m.addAttribute("logs",db.queryForList("""
            select *,case event_type when 'DEPOSIT' then '입금' when 'FAILED' then '입금 실패' when 'ALLOCATE' then '입금 배분'
            when 'SALE' then '청구 확정' when 'EXPECTED' then '승인 예정액' when 'POINT_USE' then '포인트 사용'
            when 'POINT_RETURN' then '포인트 복구' when 'CANCEL' then '취소' when 'TERMS' then '거래 조건'
            when 'TRANSFER' then '업체 변경' when 'FEE' then '운임 확정' else event_type end as label
            from tb_v2_ledger where company_id=? and occurred_at>=? and occurred_at<?
            order by id desc limit 51 offset ?
            """,company,start.atStartOfDay(),end.atStartOfDay(),page*50L));
        m.addAttribute("num",page);
        m.addAttribute("tasks",db.queryForList("""
            select task_id,sum(charge) as due,sum(paid) as paid from tb_v2_bill where company_id=? and cancelled_at is null
            group by task_id order by task_id desc limit 50
            """,company));
        if(task==null)return;
        var lines=db.queryForList("""
            select b.order_id,b.payment_kind,b.cancelled_at,b.approved_at,b.finalized_at,b.charge,b.paid,b.used_points,cast(b.pending_fee as signed) as pending_fee,b.shipment,b.store_method,o.status,i.product_name from tb_v2_bill b join tb_v2_order o on b.order_id=o.id
            left join tb_v2_order_item i on i.order_id=o.id where b.task_id=? and b.company_id=? order by b.order_id
            """,task,company);
        if(lines.isEmpty())throw new IllegalArgumentException("거래처와 Task 번호를 확인해 주세요.");
        m.addAttribute("lines",lines);m.addAttribute("tid",task);
        m.addAttribute("pool",db.queryForObject("""
            select coalesce(sum(case when event_type in ('DEPOSIT','RELEASE','MOVE_IN') then amount else -amount end),0)
            from tb_v2_ledger where company_id=? and task_id=? and event_type in ('DEPOSIT','ALLOCATE','RELEASE','REFUND','MOVE_OUT','MOVE_IN')
            """,Long.class,company,task));
    }
}
