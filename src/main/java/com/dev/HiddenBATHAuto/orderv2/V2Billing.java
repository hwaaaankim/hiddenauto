package com.dev.HiddenBATHAuto.orderv2;

import java.time.*;
import java.util.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Transactional("v2Tx")
public class V2Billing {
    @org.springframework.beans.factory.annotation.Autowired
    private void storage(com.dev.HiddenBATHAuto.orderv2.V2Storage storage){this.db=storage.jdbc;}
    private JdbcTemplate db;

    public void preflight(List<Long> orderIds) {
        if(orderIds.isEmpty())return;
        for(int i=0;i<orderIds.size();i+=500) {
            var part=orderIds.subList(i,Math.min(i+500,orderIds.size()));
            var companies=db.queryForList("select distinct company_id from tb_v2_bill where order_id in ("+
                    String.join(",",Collections.nCopies(part.size(),"?"))+") order by company_id",Long.class,part.toArray());
            if(!companies.isEmpty()){
                companies.forEach(this::lockCompany);
            }
        }
    }

    @Value("${hiddenauto.order-v2.simulate:false}")
    private boolean simulate;
    public boolean simulation() {return simulate && "hiddenauto_dev".equals(db.queryForObject("SELECT DATABASE()",String.class));}
    static LocalDateTime now(){return LocalDateTime.now(ZoneId.of("Asia/Seoul"));}
    static void require(boolean ok,String message){if(!ok) throw new IllegalArgumentException(message);}

    private void checkCharge(Order o,Bill b) {
        require(Objects.equals(o.getTask().getId(),b.task) &&
                Objects.equals(o.getTask().getRequestedBy().getCompany().getId(),b.company) &&
                (long)o.getTotalAmount()+o.getPackingCost()+o.getDeliveryCost()==b.charge+b.points-
                (b.approved?db.queryForObject("select coalesce(sum(amount),0) from tb_v2_ledger where order_id=? and company_id=? and event_type='ADJUST'",Long.class,b.id,b.company):0L),
                b.id+"번 발주의 소속 또는 금액이 정산 내역과 다릅니다.");
    }

    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public void checkProduction(Order order) {
        Bill b=locked(order.getId());
        require(b!=null,"청구 정보가 없습니다."); verifyApproved(order,b);
    }

    private void verifyApproved(Order order,Bill b){
        checkCharge(order,b);
        require(b.approved && !b.cancelled && !b.pending &&
            ("POST".equals(b.kind) || ("PRE".equals(b.kind) && b.remaining()==0)),
            b.id+"번 발주의 V2 승인·입금 상태를 확인해 주세요.");
    }

    /** Called only by V2 completion services, before the status mutation in the same transaction. */
    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public void complete(Order order,OrderStatus target){
        Bill b=locked(order.getId());
        require(b!=null,"청구 정보가 없습니다.");
        verifyApproved(order,b);
        boolean direct=com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryMethodAssignmentPolicy
                .isDirectOrSite(order.getDeliveryMethod());
        require(order.getStatus()==OrderStatus.PRODUCTION_DONE && order.getDeliveryMethod()!=null &&
                target==(direct?OrderStatus.DELIVERY_DONE:OrderStatus.DISPATCH_DONE),
                b.id+"번 발주의 생산 상태와 배송수단을 확인해 주세요.");
        require(db.update("""
            update tb_v2_bill set finalized_at=? where order_id=? and approved_at is not null
            and cancelled_at is null and finalized_at is null
            """,now(),b.id)==1,"이미 정산된 발주입니다.");
    }

    public void checkDeletion(List<Long> ids) {
        for(int i=0;i<ids.size();i+=500){
            var part=ids.subList(i,Math.min(ids.size(),i+500));
            require(db.queryForList("select order_id from tb_v2_bill where order_id in ("+
                String.join(",",Collections.nCopies(part.size(),"?"))+") limit 1",Long.class,part.toArray()).isEmpty(),
                "결제 내역이 있는 V2 발주는 삭제할 수 없습니다. 취소 가능 여부를 확인해 주세요.");
        }
    }

    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public void checkShipping(Order o,com.dev.HiddenBATHAuto.orderv2.model.caculate.DeliveryMethod next,int cost){
        updateShipping(o,next,cost,null);
    }

    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public void updateShipping(Order o,com.dev.HiddenBATHAuto.orderv2.model.caculate.DeliveryMethod next,int cost,Long actor){
        boolean changed=!Objects.equals(o.getDeliveryMethod()==null?null:o.getDeliveryMethod().getId(),
                next==null?null:next.getId());
        var b=locked(o.getId());
        require(b!=null&&!b.cancelled,"취소 또는 청구 누락 발주입니다.");
        if(!changed && cost==o.getDeliveryCost())return;
        require(next!=null && next.getId()!=null && !b.pending && cost>=0,"배송수단과 운임 확정 여부를 확인해 주세요.");
        require(o.getStatus()!=OrderStatus.DELIVERY_DONE && o.getStatus()!=OrderStatus.DISPATCH_DONE,
            "완료 건은 정산 화면에서 확인해 주세요.");
        // Keep the original fee group after approval. A routing change must not reprice an invoice.
        if(!b.approved && b.shipment!=null && b.method!=1)
            require(db.queryForObject("select count(*) from tb_v2_bill where task_id=? and shipment=? and cancelled_at is null",
                Long.class,b.task,b.shipment)==1,"미확정 묶음 운임이 연결되어 있습니다. 먼저 운임을 확인해 주세요.");
        if(cost!=o.getDeliveryCost()){
            require(!b.approved && actor!=null,"확정 후 운임 변경은 정산 정정 또는 추가 발주를 이용해 주세요.");
            checkCharge(o,b);
            int delta=Math.subtractExact(cost,o.getDeliveryCost());
            long charge=Math.addExact(b.charge,delta);
            require(charge>=0 && charge<=Integer.MAX_VALUE,"청구 금액을 확인해 주세요.");
            if(b.paid>charge)release(b,b.paid-charge,actor);
            db.update("update tb_v2_bill set charge=? where order_id=?",charge,b.id);
            require(db.update("update tb_v2_task set total_price=total_price+?,updated_at=? where id=? and total_price+? between 0 and 2147483647",
                delta,now(),b.task,delta)==1,"발주 묶음 합계를 확인해 주세요.");
            record(b.company,b.id,"FEE",delta,actor,null,"배송비 변경");
            refresh(b.company,b.task,"배송비 변경");
        }else if(changed && actor!=null)notice(b.company,b.task,"배송수단 변경");
        if(changed && !b.approved && "CUSTOMER".equals(b.channel)){
            int method=switch(Math.toIntExact(next.getId())){
                case 1 -> 1; case 5 -> 2; case 3 -> 3; case 2 -> 5; default -> 0;
            };
            db.update("update tb_v2_bill set store_method=?,shipment=? where order_id=?",method,Long.toString(b.id),b.id);
        }
    }

    public void lockCompany(long company){
        V2Storage.lock(db,"COMPANY",company);
        require(!db.queryForList("select id from tb_company where id=?",Long.class,company).isEmpty(),"거래처를 찾을 수 없습니다.");
    }

    void record(long company,Long id,String type,long amount,Long actor,String code,String note){
        db.update("""
           insert into tb_v2_ledger(company_id,order_id,event_type,amount,actor,ref_code,note,occurred_at)
           values(?,?,?,?,?,?,?,?)
           """,company,id,type,amount,actor,code,note,now());
    }

    String kind(long company){
        return db.queryForList("select payment_kind from tb_v2_terms where company_id=? for update",String.class,company)
            .stream().findFirst().orElse("PRE");
    }

    public void terms(long company,String kind,String cycle,long actor){
        require(Set.of("PRE","POST").contains(kind) && Set.of("DAY","WEEK","MONTH").contains(cycle),"거래 조건을 확인해 주세요.");
        lockCompany(company);
        db.update("""
           insert into tb_v2_terms(company_id,payment_kind,cycle,changed_by,changed_at) values(?,?,?,?,?)
           on duplicate key update payment_kind=values(payment_kind),cycle=values(cycle),changed_by=values(changed_by),changed_at=values(changed_at)
           """,company,kind,cycle,actor,now());
        record(company,null,"TERMS",0,actor,null,kind+" / "+cycle);
    }

    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public void open(Order order,String source,long charge,int used,boolean pending,Long method,String shipment,
                     V2OrderOptions.Snapshot summary,String selection,Long actor) {
        long co=order.getTask().getRequestedBy().getCompany().getId();
        db.update("""
            insert into tb_v2_bill(order_id,task_id,company_id,channel,payment_kind,charge,used_points,
             pending_fee,store_method,shipment,customer_text,production_text,selection_json,created_at)
             values(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,order.getId(),order.getTask().getId(),co,source,kind(co),charge,used,pending?1:0,method,shipment,
            summary==null?null:summary.customer(),summary==null?null:summary.production(),selection,now());
        invalidate(co,order.getTask().getId());
        if(used>0) record(co,order.getId(),"POINT_USE",-used,actor,"USE-"+order.getId(),null);
    }

    public record Bill(long id,long task,long company,String channel,String kind,long charge,int points,long paid,
            boolean pending,boolean approved,boolean cancelled,String customer,String shipment,int method) {
        public long remaining(){return charge-paid;}
        public boolean editable(){return !approved && !cancelled && paid==0;}
        public String label(){
            if(cancelled)return "취소";
            if(pending)return "배송비 확인 중";
            if(remaining()==0)return "완납";
            if(paid>0)return "일부 입금";
            return "PRE".equals(kind)?"선불 입금 대기":"후불";
        }
    }
    private Bill bill(ResultSet r,int i)throws SQLException{
        return new Bill(r.getLong("order_id"),r.getLong("task_id"),r.getLong("company_id"),
            r.getString("channel"),r.getString("payment_kind"),r.getLong("charge"),r.getInt("used_points"),
            r.getLong("paid"),r.getBoolean("pending_fee"),r.getTimestamp("approved_at")!=null,
            r.getTimestamp("cancelled_at")!=null,r.getString("customer_text"),
            r.getString("shipment"),r.getInt("store_method"));
    }
    @Transactional(transactionManager="v2Tx", readOnly=true)
    public Map<Long,Bill> byCompany(long company) {
        var rows=db.query("select order_id,task_id,company_id,channel,payment_kind,charge,used_points,paid,pending_fee,approved_at,cancelled_at,customer_text,shipment,store_method from tb_v2_bill where company_id=?",this::bill,company);
        return rows.stream().collect(java.util.stream.Collectors.toMap(Bill::id,b->b));
    }
    @Transactional(transactionManager="v2Tx", readOnly=true)
    public Map<Long,Bill> byTask(long company,long task) {
        var rows=db.query("""
            select order_id,task_id,company_id,channel,payment_kind,charge,used_points,paid,pending_fee,
                   approved_at,cancelled_at,customer_text,shipment,store_method
            from tb_v2_bill where company_id=? and task_id=?
            """,this::bill,company,task);
        return rows.stream().collect(java.util.stream.Collectors.toMap(Bill::id,b->b));
    }
    public Bill customer(long id,long company) {
        return db.query("select * from tb_v2_bill where order_id=? and company_id=?",this::bill,id,company)
            .stream().findFirst().orElse(null);
    }
    public Bill locked(long id){
        return db.query("select * from tb_v2_bill where order_id=? for update",this::bill,id).stream().findFirst().orElse(null);
    }
    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public boolean approve(Order order,Long actor){
        Bill b=locked(order.getId());
        require(b!=null,"청구 정보가 없습니다.");
        require(actor!=null && !b.approved && !b.cancelled && !b.pending && order.getStatus()==OrderStatus.REQUESTED,
            b.id+"번 발주 상태와 배송비를 확인해 주세요.");
        checkCharge(order,b);
        require("POST".equals(b.kind)||("PRE".equals(b.kind) && b.remaining()==0),
            b.id+"번 발주에 미입금액 "+b.remaining()+"원이 있습니다.");
        db.update("update tb_v2_bill set approved_at=? where order_id=?",now(),b.id);
        require(!hasReview(b.id),"미처리 변경 신청이 있습니다.");
        record(b.company,b.id,"SALE",b.charge,actor,"SALE-"+b.id,null);
        if("POST".equals(b.kind)) distribute(b.company,actor);
        return true;
    }

    public void registerProxy(Order o,String source,Long actor) {
        long co=o.getTask().getRequestedBy().getCompany().getId();
        long charge=(long)o.getTotalAmount()+o.getDeliveryCost()+o.getPackingCost();
        require(charge>=0 && o.getTotalAmount()>=0 && o.getQuantity()>=0,"V2 신규 발주에는 음수 수량 또는 금액을 등록할 수 없습니다. 기존 반품·회수 등록을 이용해 주세요.");
        open(o,source,charge,0,false,null,null,null,null,actor);
    }

    private List<Bill> unpaid(long co,long task) {
        return db.query("""
            select * from tb_v2_bill where company_id=? and task_id=? and cancelled_at is null
            and approved_at is null and payment_kind='PRE' order by order_id for update
            """,this::bill,co,task);
    }

    long available(long company,long task) {
        return db.queryForList("""
          select case when event_type in ('DEPOSIT','RELEASE','MOVE_IN') then amount else -amount end as delta from tb_v2_ledger
          where company_id=? and task_id=? and event_type in ('DEPOSIT','ALLOCATE','RELEASE','REFUND','MOVE_OUT','MOVE_IN') for update
          """,Long.class,company,task).stream().mapToLong(Long::longValue).sum();
    }

    // Task is selected explicitly. Amount alone never identifies the payer or the receipt.
    public String payment(long company,Long task,long amount,String reference,String payer,boolean success,long actor,Long intent){
        require(simulation(),"DEV에서만 모의 입금을 사용할 수 있습니다.");
        require(amount>0 && amount<=Integer.MAX_VALUE && reference!=null && reference.matches("[a-zA-Z0-9_-]{1,64}")
            && payer!=null && !payer.isBlank() && payer.length()<=100,"거래번호, 입금자와 금액을 확인해 주세요.");
        lockCompany(company);
        String code="SIM-"+reference;
        var past=db.queryForList("select * from tb_v2_ledger where ref_code=? for update",code);
        if(!past.isEmpty()){
            var row=past.get(0);
            require(((Number)row.get("company_id")).longValue()==company && Objects.equals(row.get("task_id"),task)
                    && ((Number)row.get("amount")).longValue()==amount && payer.equals(row.get("note"))
                    && (success?"DEPOSIT":"FAILED").equals(row.get("event_type")),"이미 다른 내역에 사용한 거래번호입니다.");
            return "처리된 거래번호입니다. 중복 반영하지 않았습니다.";
        }
        List<Bill> rows=task==null?List.of():unpaid(company,task);
        if(task!=null)require(db.queryForObject("select count(*) from tb_v2_bill where company_id=? and task_id=? and payment_kind='PRE'",Long.class,company,task)>0,"업체와 Task를 확인해 주세요.");
        else require("POST".equals(kind(company)) || db.queryForObject("select count(*) from tb_v2_bill where company_id=? and payment_kind='POST'",Long.class,company)>0,"선불은 Task 번호를 지정해 주세요.");
        db.update("""
            insert into tb_v2_ledger(company_id,task_id,event_type,amount,actor,ref_code,note,occurred_at)
            values(?,?,?,?,?,?,?,?)
            """,company,task,success?"DEPOSIT":"FAILED",amount,actor,code,payer,now());
        if(!success)return "입금 실패를 기록했습니다. 잔액과 승인 가능 상태는 그대로입니다.";
        if(task==null){distribute(company,actor);return "후불 입금을 반영했습니다.";}
        var matches=db.queryForList("select id,selected_ids,amount,payer from tb_v2_intent where company_id=? and task_id=? and state='OPEN' for update",company,task);
        if(intent!=null && matches.size()==1){
            var m=matches.get(0);
            var selected=Arrays.asList(m.get("selected_ids").toString().split(","));
            var group=rows.stream().filter(b->selected.contains(String.valueOf(b.id))).toList();
            if(((Number)m.get("id")).longValue()==intent && payer.equals(m.get("payer")) &&
                ((Number)m.get("amount")).longValue()==amount && group.size()==selected.size() &&
                group.stream().noneMatch(b->b.pending || b.remaining()==0 || hasReview(b.id)) &&
                group.stream().mapToLong(Bill::remaining).sum()==amount) {
                db.update("update tb_v2_intent set state='PAID',bank_ref=? where id=?",code,intent);
                for(Bill b:group)allocate(b,b.remaining(),actor);
                notice(company,task,"선택 입금 배분");
                return "결제 요청과 일치하여 선택한 발주에 배분했습니다.";
            }
        }
        if(intent==null && matches.isEmpty() && !rows.isEmpty() && rows.stream().noneMatch(b->b.pending || hasReview(b.id))
            && amount==rows.stream().mapToLong(Bill::remaining).sum() && available(company,task)==amount &&
            db.queryForObject("select count(*) from tb_v2_intent where company_id=? and task_id=?",Long.class,company,task)==0 &&
            db.queryForObject("select count(*) from tb_company where id=? and name=?",Long.class,company,payer)==1){
            for(Bill b:rows)if(b.remaining()>0)allocate(b,b.remaining(),actor);
            notice(company,task,"묶음 입금 배분");
            return "묶음 미입금액과 일치합니다. 관리자 승인 후 생산을 시작합니다.";
        }
        notice(company,task,"입금 접수 · 배분 확인 필요");
        return "자동 배분하지 않았습니다. 입금 내역과 발주를 확인하고 직접 배분해 주세요.";
    }

    public void manual(long company,long task,List<Long> ids,long actor) {
        require(ids!=null && !ids.isEmpty() && ids.size()==new HashSet<>(ids).size(),"배분할 발주를 선택해 주세요.");
        lockCompany(company);
        var rows=unpaid(company,task).stream().filter(b->ids.contains(b.id)).toList();
        require(rows.size()==ids.size() && rows.stream().allMatch(b->!b.pending && b.remaining()>0),"선택한 발주의 소속과 결제 상태를 확인해 주세요.");
        require(rows.stream().mapToLong(Bill::remaining).sum()<=available(company,task),"선택 금액이 묶음의 미배분 잔액보다 큽니다.");
        invalidate(company,task);
        for(var b:rows)allocate(b,b.remaining(),actor);
        notice(company,task,"관리자 입금 배분");
    }
    private void allocate(Bill b,long amount,long actor) {
        require(db.update("update tb_v2_bill set paid=paid+? where order_id=? and charge-paid>=? and cancelled_at is null",amount,b.id,amount)==1,"입금 배분에 실패했습니다.");
        db.update("insert into tb_v2_ledger(company_id,task_id,order_id,event_type,amount,actor,occurred_at) values(?,?,?,'ALLOCATE',?,?,?)",
            b.company,"PRE".equals(b.kind)?b.task:null,b.id,amount,actor,now());
    }

    public void distribute(long company,long actor) {
        lockCompany(company);
        long credit=db.queryForList("""
            select case when event_type in ('DEPOSIT','RELEASE','MOVE_IN') then amount else -amount end as delta
            from tb_v2_ledger where company_id=? and task_id is null and event_type in ('DEPOSIT','ALLOCATE','RELEASE','REFUND','MOVE_OUT','MOVE_IN') for update
            """,Long.class,company).stream().mapToLong(Long::longValue).sum();
        if(credit<=0)return;
        for(long debt:db.queryForList("select amount-paid from tb_v2_opening where company_id=? for update",Long.class,company)){
            long x=Math.min(credit,debt);
            if(x>0){
                db.update("update tb_v2_opening set paid=paid+? where company_id=?",x,company);
                record(company,null,"ALLOCATE",x,actor,null,"기초 잔액 수금");
                credit-=x;
            }
        }
        if(credit==0)return;
        for(Bill b:db.query("""
           select * from tb_v2_bill where company_id=? and payment_kind='POST' and approved_at is not null
           and cancelled_at is null and paid<charge order by approved_at,order_id for update
           """,this::bill,company)) {
            long applied=Math.min(credit,b.remaining());
            allocate(b,applied,actor);
            credit-=applied;
            if(credit==0)break;
        }
    }

    public void transfer(Order order,long company,long task,boolean single,long recipient) {
        Bill bill=locked(order.getId());
        require(bill!=null,"청구 정보가 없습니다.");
        require(!bill.approved && !bill.cancelled && !hasReview(bill.id),"승인된 발주는 별도 정산 정정이 필요합니다.");
        lockCompany(bill.company);lockCompany(company);
        release(bill,bill.paid,null);
        invalidate(bill.company,bill.task);invalidate(company,task);
        if(single && bill.shipment!=null && bill.method!=1)
            require(db.queryForObject("select count(*) from tb_v2_bill where task_id=? and shipment=? and cancelled_at is null",Long.class,bill.task,bill.shipment)==1,
                "묶음 운임이 적용된 발주는 전체 이전하거나 배송비를 먼저 분리해 주세요.");
        if(bill.points>0){
            require(db.update("update tb_v2_wallet set point=point+? where id=? and point<=?",bill.points,bill.company,Integer.MAX_VALUE-bill.points)==1,"포인트 복구 한도를 확인해 주세요.");
            record(bill.company,bill.id,"POINT_RETURN",bill.points,null,"TRANSFER-"+UUID.randomUUID(),null);
        }
        db.update("""
            update tb_v2_bill set task_id=?,company_id=?,payment_kind=?,charge=charge+used_points,used_points=0
            where order_id=?
            """,task,company,kind(company),bill.id);
        if(single)refresh(bill.company,bill.task,"거래처 변경 · 청구 조정");
        require(db.queryForObject("select count(*) from tb_member where company_id=? and enabled=1 and id=?",Long.class,company,recipient)==1,
            "이전할 업체의 수신 계정을 확인해 주세요.");
        record(company,bill.id,"TRANSFER",bill.charge+bill.points,null,null,"이전 Task "+bill.task);
    }

    public void changePrice(Order o,long previousCompany,boolean transferred,Long actor){
        Bill b=locked(o.getId());
        require(b!=null&&!b.approved&&!b.pending&&!b.cancelled,"미확정 발주만 가격을 조정할 수 있습니다.");
        long next=Math.addExact((long)o.getTotalAmount(),(long)o.getPackingCost()+o.getDeliveryCost())-b.points;
        require(next>=0 && next<=Integer.MAX_VALUE && (transferred || b.company==previousCompany),"청구액 또는 업체가 올바르지 않습니다.");
        if(b.paid>next)release(b,b.paid-next,actor);
        db.update("update tb_v2_bill set charge=? where order_id=?",next,b.id);
        record(b.company,b.id,"PRICE",next-b.charge,actor,null,"관리자 금액 조정");
        refresh(b.company,b.task,"발주 금액 변경");
    }
    public void fees(long company,long order,int delivery,int packing,long actor) {
        require(delivery>=0 && packing>=0,"배송비를 확인해 주세요.");
        lockCompany(company);
        Bill b=locked(order);
        require(b!=null && b.company==company && b.pending && b.editable() && (b.method!=6 || delivery==0),"이미 처리했거나 수단에 맞지 않는 운임입니다.");
        invalidate(company,b.task);
        var group=db.query("""
           select * from tb_v2_bill where task_id=? and shipment=? and cancelled_at is null order by order_id for update
           """,this::bill,b.task,b.shipment);
        require(!group.isEmpty() && group.get(0).id==order,"묶음의 첫 발주에서 배송비를 한 번만 지정해 주세요.");
        for(Bill row:group){
            require(row.pending && row.editable(),"묶음 발주 상태가 변경되었습니다.");
            var old=db.queryForMap("select delivery_cost,packing_cost from tb_v2_order where id=? for update",row.id);
            int d=row.id==order?delivery:0,p=row.id==order?packing:0;
            long change=(long)d+p-((Number)old.get("delivery_cost")).intValue()-((Number)old.get("packing_cost")).intValue();
            db.update("update tb_v2_bill set charge=charge+?,pending_fee=0 where order_id=?",change,row.id);
            db.update("update tb_v2_order set delivery_cost=?,packing_cost=?,updated_at=? where id=?",d,p,now(),row.id);
            db.update("update tb_v2_task set total_price=total_price+? where id=?",change,row.task);
            record(company,row.id,"FEE",change,actor,null,"배송비 "+d+" / 포장비 "+p);
        }
        refresh(company,b.task,"운임 확정");
    }
    boolean hasReview(long id){
        return !db.queryForList("select id from tb_v2_review where order_id=? and state='OPEN' for update",Long.class,id).isEmpty();
    }
    void invalidate(long company,long task){
        db.update("update tb_v2_intent set state='VOID' where company_id=? and task_id=? and state='OPEN'",company,task);
    }
    public boolean selection(){
        return db.queryForObject("select allow_selection from tb_v2_policy where id=1",Integer.class)==1;
    }
    public void policy(boolean enabled,long actor){
        db.update("update tb_v2_policy set allow_selection=? where id=1",enabled?1:0);
        if(!enabled)db.update("update tb_v2_intent set state='VOID' where state='OPEN'");
    }
    public void request(long co,long task,List<Long> ids,String payer,long actor){
        lockCompany(co);
        require(payer!=null&&!payer.isBlank()&&payer.strip().length()<=100,"입금자명을 확인해 주세요.");
        var rows=unpaid(co,task).stream().filter(b->b.remaining()>0).toList();
        require(!rows.isEmpty(),"미입금 선불 발주가 없습니다.");
        if(ids!=null&&!ids.isEmpty()){
            require(selection(),"현재 전체 입금만 가능합니다.");
            rows=rows.stream().filter(b->ids.contains(b.id)).toList();
            require(rows.size()==ids.size(),"발주 선택을 확인해 주세요.");
        }
        require(rows.stream().noneMatch(b->b.pending||hasReview(b.id)),"운임 또는 변경 신청 처리 후 다시 시도해 주세요.");
        invalidate(co,task);
        db.update("insert into tb_v2_intent(company_id,task_id,selected_ids,amount,payer,state,created_at,actor) values(?,?,?,?,?,'OPEN',?,?)",
            co,task,String.join(",",rows.stream().map(b->Long.toString(b.id)).toList()),rows.stream().mapToLong(Bill::remaining).sum(),payer.strip(),now(),actor);
    }
    public void notice(long co,long task,String reason){
        db.update("""
            insert into tb_v2_sms(company_id,task_id,recipient,reason,amount,created_at)
            select ?,t.id,t.requested_by_id,?,coalesce((select sum(charge-paid) from tb_v2_bill where company_id=? and task_id=t.id and cancelled_at is null),0),?
            from tb_v2_task t join tb_member recipient on recipient.id=t.requested_by_id and recipient.company_id=? where t.id=?
            """,co,reason,co,now(),co,task);
    }
    public void refresh(long co,long task,String reason){
        // Invalidate old instructions even if the customer never opened the payment form.
        db.update("insert into tb_v2_intent(company_id,task_id,selected_ids,amount,payer,state,created_at,actor) values(?,?,'',0,'','VOID',?,0)",co,task,now());
        invalidate(co,task);
        notice(co,task,reason);
    }
    public void registered(com.dev.HiddenBATHAuto.orderv2.model.task.Task t){
        long co=t.getRequestedBy().getCompany().getId();
        notice(co,t.getId(),"신규 발주");
    }
    void release(Bill b,long amount,Long actor){
        if(amount==0)return;
        require(amount>0 && amount<=b.paid && db.update("update tb_v2_bill set paid=paid-? where order_id=? and paid>=?",amount,b.id,amount)==1,"배분액을 확인해 주세요.");
        db.update("insert into tb_v2_ledger(company_id,task_id,order_id,event_type,amount,actor,occurred_at) values(?,?,?,'RELEASE',?,?,?)",
            b.company,"PRE".equals(b.kind)?b.task:null,b.id,amount,actor,now());
    }
    public void opening(long co,long amount,long actor){
        lockCompany(co);
        require(amount>0 && amount<=999999999999L,"기초 미수액을 확인해 주세요.");
        db.update("insert into tb_v2_opening(company_id,amount) values(?,?)",co,amount);
        record(co,null,"OPENING",amount,actor,"OPENING-"+co,"기초 미수");
        distribute(co,actor);
    }
    public void pool(long co,long task,Long target,long amount,String reference,long actor){
        lockCompany(co);
        require(amount>0&&amount<=available(co,task)&&reference!=null&&reference.matches("[a-zA-Z0-9_-]{1,64}"),"잔액 또는 처리번호를 확인해 주세요.");
        require(simulation(),"DEV 전용입니다.");
        if(target!=null)require(target!=task && unpaid(co,target).stream().anyMatch(b->!b.pending&&b.remaining()>0),"같은 업체의 다른 선불 Task를 지정해 주세요.");
        db.update("insert into tb_v2_ledger(company_id,task_id,event_type,amount,actor,ref_code,occurred_at) values(?,?,?,?,?,?,?)",
          co,task,target==null?"REFUND":"MOVE_OUT",amount,actor,"OUT-"+reference,now());
        if(target!=null)db.update("insert into tb_v2_ledger(company_id,task_id,event_type,amount,actor,ref_code,occurred_at) values(?,?,'MOVE_IN',?,?,?,?)",
          co,target,amount,actor,"IN-"+reference,now());
        notice(co,task,target==null?"환불 처리":"선수금 이동");
    }
    public void reallocate(long co,long from,long to,long amount,long actor){
        lockCompany(co);
        Bill a=locked(from),b=locked(to);
        require(from!=to&&a!=null&&b!=null&&a.company==co&&b.company==co&&"POST".equals(a.kind)&&"POST".equals(b.kind)
            &&a.approved&&b.approved&&!a.cancelled&&!b.cancelled&&amount>0&&amount<=b.remaining(),"같은 업체의 확정된 후불 발주와 금액을 확인해 주세요.");
        release(a,amount,actor);allocate(b,amount,actor);
    }
    public void correction(long co,long id,long delta,String reason,String key,long actor){
        lockCompany(co);
        Bill b=locked(id);
        require(b!=null&&b.company==co&&b.approved&&!b.cancelled&&delta!=0&&Math.abs(delta)<=Integer.MAX_VALUE&&delta!=Long.MIN_VALUE
            &&reason!=null&&!reason.isBlank()&&reason.length()<=400&&key!=null&&key.matches("[a-zA-Z0-9_-]{1,64}"),"정정 대상·금액·사유·처리번호를 확인해 주세요.");
        long next=Math.addExact(b.charge,delta);
        require(next>=0&&next<=Integer.MAX_VALUE&&(!"PRE".equals(b.kind)||delta<0),"선불 추가금은 별도 발주로 등록해 주세요.");
        if(next<b.paid)release(b,b.paid-next,actor);
        db.update("update tb_v2_bill set charge=? where order_id=?",next,id);
        record(co,id,"ADJUST",delta,actor,"ADJ-"+key,reason.strip());
        if("POST".equals(b.kind))distribute(co,actor);
        refresh(co,b.task,"정산 정정");
    }
}
