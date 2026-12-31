package com.dev.HiddenBATHAuto.orderv2;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled", havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2OrderRecords {
    @org.springframework.beans.factory.annotation.Autowired
    private void storage(com.dev.HiddenBATHAuto.orderv2.V2Storage storage){this.db=storage.jdbc;}
    private JdbcTemplate db;
    

    private static LocalDateTime now() { return LocalDateTime.now(ZoneId.of("Asia/Seoul")); }

    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public void capture(Order order, String source) {
        db.update("""
            INSERT INTO tb_v2_order_origin(order_id,first_task_id,source_kind,recorded_at)
            VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE first_task_id=first_task_id
            """, order.getId(),order.getTask().getId(),source,now());
    }

    @Transactional(transactionManager="v2Tx", propagation=Propagation.MANDATORY)
    public void beforeTransfer(Order order) {
        capture(order,"EXISTING");
        if (!db.queryForList("SELECT state FROM tb_v2_order_return WHERE order_id=? AND state IN ('PENDING','APPROVED') FOR UPDATE",
                String.class,order.getId()).isEmpty())
            throw new IllegalStateException("반품 신청 또는 승인 내역이 있는 발주는 업체를 변경할 수 없습니다.");
    }

    public long receipt(Order order) {
        return db.queryForList("SELECT first_task_id FROM tb_v2_order_origin WHERE order_id=?",Long.class,order.getId())
            .stream().findFirst().orElseGet(()->order.getTask().getId());
    }

    public boolean hasBill(long id) {
        return !db.queryForList("select order_id from tb_v2_bill where order_id=?",Long.class,id).isEmpty();
    }

    public List<Long> receipts(long task) {
        return db.queryForList("""
            SELECT DISTINCT COALESCE(r.first_task_id,o.task_id) FROM tb_v2_order o
            LEFT JOIN tb_v2_order_origin r ON r.order_id=o.id WHERE o.task_id=?
            """,Long.class,task);
    }

    static boolean eligible(boolean standard,int quantity,long method,String status,LocalDateTime placed,LocalDateTime at) {
        return standard && quantity>0 && placed!=null && !at.isBefore(placed) && !at.isAfter(placed.plusDays(14))
            && (((method==1 || method==5) && "DELIVERY_DONE".equals(status))
                || ((method==2 || method==3) && "DISPATCH_DONE".equals(status)));
    }

    public boolean available(Order o) {
        return o.getStatus()!=null && o.getDeliveryMethod()!=null && o.getDeliveryMethod().getId()!=null
            && eligible(o.isStandard(),o.getQuantity(),o.getDeliveryMethod().getId(),o.getStatus().name(),o.getCreatedAt(),now());
    }

    public record Result(String state,String response) {
        public String label() {
            return switch(state) {
                case "APPROVED" -> "승인";
                case "DECLINED" -> "반려";
                default -> "검토 중";
            };
        }
    }

    public Result result(long order,long company) {
        return db.query("SELECT state,response_text FROM tb_v2_order_return WHERE order_id=? AND company_id=?",
            (rs,i)->new Result(rs.getString(1),rs.getString(2)),order,company).stream().findFirst().orElse(null);
    }

    private static String clean(String value) {
        if (value==null || value.isBlank() || value.length()>500) throw new ResponseStatusException(BAD_REQUEST);
        return value.strip();
    }

    private record Current(long company,boolean standard,int quantity,long method,String status,LocalDateTime created) {}
    private Current lock(long order) {
        if(db.queryForList("select id from tb_v2_order where id=? for update",Long.class,order).isEmpty())
            throw new ResponseStatusException(NOT_FOUND);
        return db.query("""
            SELECT m.company_id,o.standard,o.quantity,o.delivery_method_id,o.status,o.created_at FROM tb_v2_order o
            JOIN tb_v2_task t ON t.id=o.task_id JOIN tb_member m ON m.id=t.requested_by_id WHERE o.id=?
            """,(rs,i)->new Current(rs.getLong(1),rs.getBoolean(2),rs.getInt(3),rs.getLong(4),rs.getString(5),
                rs.getObject(6,LocalDateTime.class)),order).stream().findFirst()
                .orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }

    @Transactional("v2Tx")
    public void request(long order,long company,long actor,String reason) {
        Current c=lock(order);
        if (c.company()!=company) throw new ResponseStatusException(NOT_FOUND);
        LocalDateTime at=now();
        if (!eligible(c.standard(),c.quantity(),c.method(),c.status(),c.created(),at))
            throw new ResponseStatusException(CONFLICT);
        if (!db.queryForList("SELECT order_id FROM tb_v2_order_return WHERE order_id=? FOR UPDATE",Long.class,order).isEmpty())
            throw new ResponseStatusException(CONFLICT);
        db.update("""
            INSERT INTO tb_v2_order_return(order_id,company_id,member_id,reason,requested_at,state)
            VALUES(?,?,?,?,?,'PENDING')
            """,order,company,actor,clean(reason),at);
    }

    public List<Map<String,Object>> queue(int page) {
        return db.queryForList("""
            SELECT r.*,o.task_id FROM tb_v2_order_return r LEFT JOIN tb_v2_order o ON o.id=r.order_id
            ORDER BY CASE WHEN r.state='PENDING' THEN 0 ELSE 1 END,r.requested_at DESC,r.order_id DESC
            LIMIT 31 OFFSET ?
            """,30L*page);
    }

    @Transactional("v2Tx")
    public void review(long order,long reviewer,String decision,String response) {
        if (!Set.of("APPROVED","DECLINED").contains(decision)) throw new ResponseStatusException(BAD_REQUEST);
        if ("APPROVED".equals(decision)) {
            Current c=lock(order);
            LocalDateTime at=db.queryForList("""
                SELECT requested_at FROM tb_v2_order_return WHERE order_id=? AND company_id=? AND state='PENDING' FOR UPDATE
                """,LocalDateTime.class,order,c.company()).stream().findFirst().orElseThrow(()->new ResponseStatusException(CONFLICT));
            if (!eligible(c.standard(),c.quantity(),c.method(),c.status(),c.created(),at))
                throw new ResponseStatusException(CONFLICT);
        }
        if (db.update("""
            UPDATE tb_v2_order_return SET state=?,reviewer_id=?,reviewed_at=?,response_text=?
            WHERE order_id=? AND state='PENDING'
            """,decision,reviewer,now(),clean(response),order)!=1) throw new ResponseStatusException(CONFLICT);
    }
}
