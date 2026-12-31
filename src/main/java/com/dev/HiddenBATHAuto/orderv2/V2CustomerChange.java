package com.dev.HiddenBATHAuto.orderv2;

import java.util.*;
import com.dev.HiddenBATHAuto.orderv2.enums.notification.OrderNotificationAudience;
import com.dev.HiddenBATHAuto.orderv2.model.task.audit.CustomerOrderSearchSnapshot;
import java.time.LocalDate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderChangeAuditService;
import com.dev.HiddenBATHAuto.orderv2.enums.order.*;
import com.dev.HiddenBATHAuto.orderv2.dto.orderchange.OrderFieldChangeCommand;
import com.dev.HiddenBATHAuto.storefront.checkout.V2StorePreviewService;
import com.dev.HiddenBATHAuto.storefront.checkout.V2StoreCheckoutPolicy;
import static com.dev.HiddenBATHAuto.orderv2.V2Billing.require;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2CustomerChange {
    @org.springframework.beans.factory.annotation.Autowired
    private void storage(com.dev.HiddenBATHAuto.orderv2.V2Storage storage){this.db=storage.jdbc;}
    private JdbcTemplate db;
    @jakarta.persistence.PersistenceContext(unitName="orderV2") private EntityManager em;
    private final V2Billing billing;
    private final V2StorePreviewService catalog;
    private final V2OrderChangeAuditService audit;

    @Transactional("v2Tx")
    public void change(long company,PrincipalDetails actor,long id,String action,String name,String phone,String detail,LocalDate date) {
        billing.lockCompany(company);
        var b=billing.locked(id);
        require(b!=null && b.company()==company && b.editable() && !billing.hasReview(id),"입금 또는 승인된 발주이거나 변경할 수 없습니다.");
        var o=em.find(Order.class,id,LockModeType.PESSIMISTIC_WRITE);
        require(o!=null && o.getTask().getRequestedBy().getCompany().getId()==company && o.getStatus()==OrderStatus.REQUESTED,"발주 상태가 변경되었습니다.");
        require(billing.available(company,b.task())==0,"관리자가 입금 내역을 확인 중입니다.");
        // Snapshot the locked row before the first mutation. Search history must keep the original contact and address.
        var before=CustomerOrderSearchSnapshot.from(o);
        var changes=new ArrayList<OrderFieldChangeCommand>();
        boolean cancel="cancel".equals(action);
        if(cancel){
            cancel(o,b,actor.getId());
            changes.add(field("status","발주 상태","고객 발주","취소"));
        } else {
            require("edit".equals(action),"잘못된 변경 요청입니다.");
            name=V2Checkout.contact(name,50);phone=V2Checkout.contact(phone,30);
            require(detail!=null && detail.length()<=255,"상세 주소를 확인해 주세요.");
            boolean site=b.method()==2;
            String old=site?o.getSiteDetailAddress():o.getDetailAddress();
            var original=o.getPreferredDeliveryDate().toLocalDate();
            if(!Objects.equals(original,date)||!Objects.equals(Objects.toString(old,""),detail)){
                require(date!=null && !date.isBefore(original) && !date.isBefore(catalog.today()) && !date.isAfter(catalog.calendarThrough())
                    && V2StoreCheckoutPolicy.isBusinessDay(date,catalog.holidays()::contains),"기존 희망일 이후의 영업일을 선택해 주세요.");
                require(b.method()==1 || db.queryForObject("select count(*) from tb_v2_bill where task_id=? and store_method=? and cancelled_at is null",
                    Long.class,b.task(),b.method())==1,"배송비 재계산이 필요한 묶음은 관리자에게 문의해 주세요.");
                if(site)o.setSiteDetailAddress(detail);
                o.setDetailAddress(detail);
                o.setPreferredDeliveryDate(date.atStartOfDay());
                changes.add(field("preferredDeliveryDate","배송희망일",original,date));
                changes.add(field(site?"siteAddress":"deliveryAddress","상세 주소",old,detail));
            }
            changes.add(field("ordererName","주문자",o.getOrdererName(),name));
            changes.add(field("ordererPhone","연락처",o.getOrdererPhone(),phone));
            o.setOrdererName(name);o.setOrdererPhone(phone);
            changes.removeIf(c->!c.isActuallyChanged());
            if(changes.isEmpty())return;
        }
        o.setUpdatedAt(V2Billing.now());em.flush();billing.refresh(company,b.task(),cancel?"고객 취소":"발주 수정");
        audit.recordOrderChange(o,OrderChangeSourceArea.CUSTOMER,actor.getId(),actor.getUsername(),actor.getName(),
            cancel?"CUSTOMER_CANCEL":"CUSTOMER_EDIT",cancel?"고객 발주 취소":"고객 발주 수정","/customer/v2/orderDetail/"+id,changes,
            OrderNotificationAudience.RELATED_USERS,null,null,List.of(),before);
    }

    private OrderFieldChangeCommand field(String key,String label,Object before,Object after) {
        return OrderFieldChangeCommand.of(key,label,before,after,OrderWorkArea.PRODUCTION,OrderWorkArea.DISPATCH,OrderWorkArea.DELIVERY);
    }

    @Transactional("v2Tx")
    public void submit(long co,long task,List<Long> ids,PrincipalDetails actor,String action,String reason) {
        billing.lockCompany(co);
        var rows=db.queryForList("select order_id from tb_v2_bill where company_id=? and task_id=? and cancelled_at is null and approved_at is null order by order_id for update",Long.class,co,task);
        if("all".equals(action)){
            require(db.queryForObject("select count(*) from tb_v2_bill where company_id=? and task_id=? and approved_at is not null and cancelled_at is null",Long.class,co,task)==0,"이미 승인된 발주는 전체 취소할 수 없습니다.");
            ids=rows;
        }
        require(ids!=null&&!ids.isEmpty()&&new HashSet<>(ids).size()==ids.size()&&rows.containsAll(ids),"미확정 발주를 선택해 주세요.");
        boolean modify="modify".equals(action);
        require(!modify||(reason!=null&&!reason.isBlank()&&reason.length()<=400),"변경할 내용을 입력해 주세요.");
        for(long id:ids){
            var b=billing.locked(id);
            require(!billing.hasReview(id),"이미 검토 중인 발주입니다.");
            if(!modify && b.editable() && billing.available(co,task)==0){
                change(co,actor,id,"cancel",null,null,null,null);
            }else{
                billing.invalidate(co,task);
                db.update("insert into tb_v2_review(company_id,order_id,category,reason,state,requested_at,member_id) values(?,?,?,?,'OPEN',?,?)",
                    co,id,modify?"EDIT":"CANCEL",modify?reason.strip():"발주 취소",V2Billing.now(),actor.getId());
            }
        }
    }

    @Transactional("v2Tx")
    public void review(long co,long id,PrincipalDetails actor,String decision){
        reviewBy(co,id,actor.getId(),actor.getUsername(),actor.getName(),decision);
    }

    @Transactional("v2Tx")
    public void reviewBy(long co,long id,long actorId,String username,String name,String decision){
        billing.lockCompany(co);
        var b=billing.locked(id);
        require(b!=null&&b.company()==co&&!b.cancelled()&&!b.approved(),"미확정 발주를 확인해 주세요.");
        var o=em.find(Order.class,id,LockModeType.PESSIMISTIC_WRITE);
        require(o!=null&&o.getStatus()==OrderStatus.REQUESTED,"발주 상태가 변경되었습니다.");
        if(!"adminCancel".equals(decision)){
            String category="cancelReview".equals(decision)?"CANCEL":"EDIT";
            require(db.update("update tb_v2_review set state=?,reviewer=?,reviewed_at=? where company_id=? and order_id=? and state='OPEN' and (category=? or ?='reject')",
                "reject".equals(decision)?"REJECTED":"DONE",actorId,V2Billing.now(),co,id,category,decision)==1,"처리된 요청이거나 유형이 다릅니다.");
            if(!"cancelReview".equals(decision)){billing.notice(co,b.task(),"변경 신청 처리");return;}
        }else require(!billing.hasReview(id),"고객 요청을 먼저 처리해 주세요.");
        var before=CustomerOrderSearchSnapshot.from(o);
        billing.release(b,b.paid(),actorId);
        cancel(o,b,actorId);
        em.flush();
        billing.refresh(co,b.task(),"관리자 취소");
        audit.recordOrderChange(o,OrderChangeSourceArea.MANAGEMENT,actorId,username,name,
          "ADMIN_CANCEL","관리자 취소","/management/v2/accounts",List.of(field("status","발주 상태","고객 발주","취소")),
          OrderNotificationAudience.RELATED_USERS,null,null,List.of(),before);
    }

    private void cancel(Order o,V2Billing.Bill b,long actor){
        var now=V2Billing.now();
        long id=b.id(),company=b.company();
        int removed=Math.addExact(o.getTotalAmount(),Math.addExact(o.getPackingCost(),o.getDeliveryCost()));
        if(b.method()!=1 && b.shipment()!=null) {
            var peers=db.queryForList("""
                select order_id from tb_v2_bill where task_id=? and shipment=? and order_id<>? and cancelled_at is null
                order by order_id for update
                """,Long.class,b.task(),b.shipment(),id);
            if(!peers.isEmpty()) {
                for(long peer:peers) require(billing.locked(peer).editable(),"이미 입금·승인된 배송 묶음은 관리자에게 문의해 주세요.");
                int retained=o.getPackingCost()+o.getDeliveryCost();
                if(retained!=0){
                    db.update("update tb_v2_bill set charge=charge+? where order_id=?",retained,peers.get(0));
                    db.update("update tb_v2_order set packing_cost=packing_cost+?,delivery_cost=delivery_cost+? where id=?",
                        o.getPackingCost(),o.getDeliveryCost(),peers.get(0));
                    removed-=retained;
                }
                db.update("""
                    update tb_v2_bill set shipment=?,pending_fee=? where task_id=? and shipment=? and order_id<>? and cancelled_at is null
                    """,peers.get(0).toString(),b.method()==2?0:1,b.task(),b.shipment(),id);
            }
        }
        require(db.update("update tb_v2_bill set cancelled_at=? where order_id=? and cancelled_at is null and approved_at is null and paid=0",now,id)==1,"이미 처리한 발주입니다.");
        o.setStatus(OrderStatus.CANCELED);
        db.update("delete from tb_v2_delivery_order_index where order_id=?",id);
        db.update("update tb_v2_task set total_price=total_price-?,updated_at=? where id=?",removed,now,b.task());
        if(b.points()>0){
            require(db.update("update tb_v2_wallet set point=point+? where id=? and point<=?",b.points(),company,Integer.MAX_VALUE-b.points())==1,"포인트 복구 한도를 확인해 주세요.");
            billing.record(company,id,"POINT_RETURN",b.points(),actor,"RETURN-"+id,null);
        }
        billing.record(company,id,"CANCEL",b.charge(),actor,"CANCEL-"+id,null);
    }
}
