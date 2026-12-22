package com.dev.HiddenBATHAuto.service.productmaster;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Serialize order changes per product type, independently of visible pages and filters. */
@Service
public class SeriesOrderService {
  private final JdbcTemplate db;
  public SeriesOrderService(JdbcTemplate db) { this.db=db; }
  public record Item(long categoryId, String category, long seriesId, String series, long count) {}
  public record Change(long categoryId, List<Long> before, List<Long> after) {}
  private record Pair(long category,long series) {}
  private static final String QUERY="""
      SELECT m.category_id,c.customer_label,m.series_id,s.customer_label,COUNT(*)
      FROM v_pm_series_member m
      JOIN tb_pm_attribute_value c ON c.id=m.category_id
      JOIN tb_pm_attribute_value s ON s.id=m.series_id
      LEFT JOIN tb_pm_series_order o ON o.non_standard=m.non_standard
          AND o.category_id=m.category_id AND o.series_id=m.series_id
      WHERE m.non_standard=?
      GROUP BY m.category_id,c.customer_label,m.series_id,s.customer_label,c.sort_order,o.display_position
      ORDER BY c.sort_order,m.category_id,o.display_position IS NULL,o.display_position,MIN(m.product_id),m.series_id
      """;
  @Transactional(readOnly=true)
  public List<Item> list(boolean custom) {
    return db.query(QUERY,(rs,i)->new Item(rs.getLong(1),rs.getString(2),rs.getLong(3),rs.getString(4),rs.getLong(5)),custom);
  }
  private void lock(boolean custom){
    db.queryForObject("SELECT non_standard FROM tb_pm_series_lock WHERE non_standard=? FOR UPDATE",Integer.class,custom);
  }
  // Called after JPA flush, within the same READ_COMMITTED transaction.
  void synchronize(boolean custom) {
    lock(custom);
    persist(custom,list(custom),List.of());
  }
  @Transactional(isolation=Isolation.READ_COMMITTED)
  public List<Item> save(boolean custom,List<Change> changes) {
    if(changes==null || changes.isEmpty())throw new IllegalArgumentException("순서를 변경할 대분류를 선택해 주세요.");
    lock(custom);
    persist(custom,list(custom),changes);
    return list(custom);
  }
  private void persist(boolean custom,List<Item> current,List<Change> changes){
    var order=new LinkedHashMap<Long,List<Long>>();
    for(Item item:current)order.computeIfAbsent(item.categoryId(),k->new ArrayList<>()).add(item.seriesId());
    Set<Long> seen=new HashSet<>();
    for(Change change:changes) {
      if(change==null || !seen.add(change.categoryId()))throw new IllegalArgumentException("대분류가 비어 있거나 중복되었습니다.");
      List<Long> prior=order.get(change.categoryId());
      if(prior==null || !prior.equals(change.before()))
        throw new IllegalStateException("대분류 "+change.categoryId()+"의 시리즈 구성이나 순서가 변경되었습니다. 창을 다시 열어 순서를 확인해 주세요.");
      if(change.after()==null || prior.size()!=change.after().size() || !new HashSet<>(prior).equals(new HashSet<>(change.after())))
        throw new IllegalArgumentException("대분류 "+change.categoryId()+"의 시리즈가 빠졌거나 중복되었습니다. 같은 대분류 안에서만 이동해 주세요.");
      order.put(change.categoryId(),change.after());
    }
    Map<Pair,Long> old=new HashMap<>();
    db.query("SELECT category_id,series_id,display_position FROM tb_pm_series_order WHERE non_standard=?",
        rs->{old.put(new Pair(rs.getLong(1),rs.getLong(2)),rs.getLong(3));},custom);
    List<Object[]> batch=new ArrayList<>();
    order.forEach((category,series)->{
      long pos=0;
      for(long id:series)if(!Objects.equals(old.remove(new Pair(category,id)),++pos))
        batch.add(new Object[]{custom,category,id,pos});
    });
    if(!batch.isEmpty())db.batchUpdate("""
        INSERT INTO tb_pm_series_order(non_standard,category_id,series_id,display_position) VALUES(?,?,?,?)
        ON DUPLICATE KEY UPDATE display_position=VALUES(display_position)
        """,batch);
    if(!old.isEmpty())db.batchUpdate("DELETE FROM tb_pm_series_order WHERE non_standard=? AND category_id=? AND series_id=?",
        old.keySet().stream().map(p->new Object[]{custom,p.category(),p.series()}).toList());
  }
}
