package com.dev.HiddenBATHAuto.orderv2;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.model.task.*;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2MemberRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2TeamCategoryRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.caculate.V2DeliveryMethodRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.*;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderRegistrationAuditService;
import com.dev.HiddenBATHAuto.orderv2.enums.order.OrderChangeSourceArea;
import com.dev.HiddenBATHAuto.storefront.checkout.V2StorePreviewService;
import com.dev.HiddenBATHAuto.storefront.checkout.V2StorePreviewService.*;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2Checkout {
    private final com.dev.HiddenBATHAuto.orderv2.V2OrderAssets answerFiles;
    private final V2StorePreviewService catalog;
    private final V2OrderOptions options;
    private final V2OrderRecords records;
    private final V2TaskRepository tasks;
    private final V2OrderRepository orders;
    private final V2MemberRepository members;
    private final V2TeamCategoryRepository teams;
    private final V2DeliveryMethodRepository methods;
    private final V2OrderRegistrationAuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private void storage(com.dev.HiddenBATHAuto.orderv2.V2Storage storage){this.db=storage.jdbc;}
    private JdbcTemplate db;
    private final ObjectMapper mapper;
    private final V2Billing billing;

    public record Submit(UUID requestId, Checkout checkout, BigDecimal expected, boolean pending) {}
    public record Receipt(long taskId) {}

    private String json(Object value) {
        try {return mapper.writeValueAsString(value);}
        catch (java.io.IOException e) {throw new IllegalArgumentException("발주 정보를 저장할 수 없습니다.",e);}
    }

    static int won(BigDecimal amount) {
        try {return amount.intValueExact();}
        catch (ArithmeticException e) {throw new IllegalArgumentException("원 단위 정수 범위를 벗어난 금액입니다. 관리자에게 문의해 주세요.");}
    }

    static long method(long code) {
        return switch (Math.toIntExact(code)) {
            case 1 -> 1L;
            case 2 -> 5L;
            case 3,4 -> 3L;
            case 5,6 -> 2L;
            default -> throw new IllegalArgumentException("배송 수단을 다시 선택해 주세요.");
        };
    }

    static String contact(String text,int limit) {
        if(text==null || text.isBlank() || text.length()>limit) throw new IllegalArgumentException("주문자 이름과 연락처를 확인해 주세요.");
        return text.strip();
    }

    private static String category(String label) {
        return switch(label.replace(" ","")) {
            case "슬라이드" -> "슬라이드장";
            case "플랩" -> "플랩장";
            default -> label.replace(" ","");
        };
    }

    @Transactional("v2Tx")
    public Receipt submit(PrincipalDetails actor,long company,Submit request) {
        if(request.requestId()==null || request.expected()==null || request.checkout()==null)
            throw new IllegalArgumentException("배송비를 다시 확인해 주세요.");
        String key=request.requestId().toString();
        String data=json(request);
        if(data.length()>4000000)throw new IllegalArgumentException("한 번에 접수할 수 있는 용량을 초과했습니다. 품목을 나눠 주세요.");
        long member=actor.getId();
        billing.lockCompany(company);
        var prior=db.queryForList("select task_id,payload,company_id from tb_v2_checkout where member_id=? and request_id=? for update",member,key);
        if(!prior.isEmpty()) {
            var row=prior.get(0);
            if(!data.equals(row.get("payload")) || ((Number)row.get("company_id")).longValue()!=company)
                throw new IllegalArgumentException("이미 접수한 발주입니다. 발주관리에서 확인해 주세요.");
            return new Receipt(((Number)row.get("task_id")).longValue());
        }
        Result quote=catalog.checkout(company,request.checkout());
        if(quote.payable().compareTo(request.expected())!=0 || request.pending()!=quote.pending())
            throw new IllegalArgumentException("청구액이 변경되었습니다. 배송비를 다시 확인해 주세요.");
        var owner=members.findById(member).orElseThrow();
        if(!Objects.equals(owner.getCompany().getId(),company)) throw new IllegalArgumentException("소속 업체를 확인해 주세요.");
        int points=won(quote.points());
        if(points>0 && db.update("update tb_v2_wallet set point=point-? where id=? and point>=?",points,company,points)!=1)
            throw new IllegalArgumentException("보유 포인트가 부족합니다.");
        LocalDateTime now=V2Billing.now();
        Task task=new Task();
        task.setRequestedBy(owner);
        task.setCreatedAt(now);
        task.setUpdatedAt(now);
        task.setTotalPrice(won(quote.payable().add(quote.points())));
        task=tasks.saveAndFlush(task);
        db.update("insert into tb_v2_checkout(member_id,request_id,company_id,payload,task_id) values(?,?,?,?,?)",
                member,key,company,data,task.getId());
        var categories=teams.findByTeamName("생산팀");
        long checkTotal=0;
        var shipment=new HashMap<String,Long>();
        for(int i=0;i<quote.lines().size();i++) {
            var line=quote.lines().get(i);
            var item=line.item();
            var summary=options.snapshot(company,item);
            var order=new Order();
            order.setTask(task);
            order.setStatus(OrderStatus.REQUESTED);
            order.setCreatedAt(now);
            order.setUpdatedAt(now);
            order.setStandard(!item.custom());
            var cat=categories.stream().filter(t->category(t.getName()).equals(category(item.category())))
                .findFirst().orElseThrow(()->new IllegalArgumentException("생산 분류를 확인해 주세요. "+item.category()));
            order.setProductCategory(cat);
            long code=request.checkout().lines().get(i).methodId();
            order.setDeliveryMethod(methods.findById(method(code)).orElseThrow());
            var a=line.address();
            order.setZipCode(a.zip());order.setDoName(a.province());order.setSiName(a.city());order.setGuName(a.district());
            order.setRoadAddress(a.road());order.setJibunAddress(a.jibun());order.setDetailAddress(a.detail());
            if(code==2) {
                order.setSiteZipCode(a.zip());order.setSiteDoName(a.province());order.setSiteSiName(a.city());order.setSiteGuName(a.district());
                order.setSiteRoadAddress(a.road());order.setSiteJibunAddress(a.jibun());order.setSiteDetailAddress(a.detail());
            }
            var c=line.contacts();
            if(c==null) throw new IllegalArgumentException("주문자 정보를 확인해 주세요.");
            order.setOrdererName(contact(c.orderer(),50));order.setOrdererPhone(contact(c.phone(),30));
            if(c.manager()!=null && !c.manager().isBlank() || c.managerPhone()!=null && !c.managerPhone().isBlank()) {
                String manager="현장 담당자 "+Objects.toString(c.manager(),"")+" "+Objects.toString(c.managerPhone(),"");
                if(manager.length()>200)throw new IllegalArgumentException("현장 담당자 정보를 확인해 주세요.");
                order.setOrderComment(manager.strip());
            }
            order.setPreferredDeliveryDate(line.date().atStartOfDay());
            order.setQuantity(line.quantity());order.setProductCost(won(item.price()));
            int product=Math.multiplyExact(order.getProductCost(),line.quantity());
            order.setSupplyPrice(product);order.setTotalAmount(product);
            order.setDeliveryCost(Objects.requireNonNullElse(line.delivery(),0));
            order.setPackingCost(Objects.requireNonNullElse(line.packing(),0));
            order.setAdminMemo(summary.adminMemo());
            OrderItem oi=new OrderItem();oi.setProductName(item.name());oi.setQuantity(line.quantity());
            oi.setOptionJson(json(summary.optionJson()));order.setOrderItem(oi);
            order=orders.saveAndFlush(order);
            records.capture(order,"CUSTOMER");
            answerFiles.attach(order.getId(),item.selection().answers(),catalog.actor(company));
            int used=Math.min(points,product);
            points-=used;
            long due=(long)product+order.getDeliveryCost()+order.getPackingCost()-used;
            checkTotal+=due;
            shipment.putIfAbsent(line.shippingGroup(),order.getId());
            com.fasterxml.jackson.databind.node.ObjectNode selection=mapper.valueToTree(item.selection());
            selection.set("_productionFields",mapper.valueToTree(summary.productionFields()));
            selection.set("_managementFields",mapper.valueToTree(summary.managementFields()));
            billing.open(order,"CUSTOMER",due,used,line.delivery()==null || line.packing()==null,
                    code,shipment.get(line.shippingGroup()).toString(),summary,json(selection),member);
            audit.recordRegistration(order,OrderChangeSourceArea.CUSTOMER,member,actor.getUsername(),actor.getName(),
                "CUSTOMER_REGISTER","고객 발주 접수","/customer/v2/checkout");
        }
        if(points!=0 || checkTotal!=won(quote.payable())) throw new IllegalStateException("발주 합계가 일치하지 않습니다.");
        billing.registered(task);
        return new Receipt(task.getId());
    }
}
