package com.dev.HiddenBATHAuto.orderv2;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2Storage {
    final HikariDataSource source;
    public final JdbcTemplate jdbc;
    public V2Storage(@Qualifier("dataSource") HikariDataSource original,
            @org.springframework.beans.factory.annotation.Value("${hiddenauto.order-v2.username}") String username,
            @org.springframework.beans.factory.annotation.Value("${hiddenauto.order-v2.password}") String password) {
        if(!"hiddenauto_v2".equals(username) || username.equalsIgnoreCase(original.getUsername())
                || password==null || password.isBlank())
            throw new IllegalStateException("별도 DEV 발주 계정과 암호를 설정하세요.");
        // Check before opening any connection with V2 credentials, including on a mistaken WWW activation.
        if(!"hiddenauto_dev".equals(new JdbcTemplate(original).queryForObject("select database()",String.class)))
            throw new IllegalStateException("V2는 DEV에서만 사용할 수 있습니다.");
        // This pool belongs to this component and is never a second auto-configured DataSource bean.
        source=new HikariDataSource();
        jdbc=new JdbcTemplate(source);
        try {
            source.setPoolName("HiddenAuto-OrderV2");
            source.setMinimumIdle(0);
            source.setMaximumPoolSize(4);
            source.setConnectionTimeout(original.getConnectionTimeout());
            source.setMaxLifetime(original.getMaxLifetime());
            if(original.getJdbcUrl()==null || original.getJdbcUrl().isBlank())
                throw new IllegalStateException("V2 전용 연결에 사용할 DEV JDBC 주소가 없습니다.");
            source.setJdbcUrl(original.getJdbcUrl());
            if(original.getDriverClassName()!=null)source.setDriverClassName(original.getDriverClassName());
            source.setUsername(username);
            source.setPassword(password);
            var properties = new java.util.Properties();
            properties.putAll(original.getDataSourceProperties());
            properties.keySet().removeIf(k -> k.toString().matches("(?i)user(name)?|password.*|credential.*"));
            if(original.getJdbcUrl().matches("(?is).*[?&;](user(name)?|password[^=]*)=.*"))
                throw new IllegalStateException("JDBC URL에서 계정 정보를 분리하세요.");
            source.setDataSourceProperties(properties);

            verifySchema();
        } catch(RuntimeException e) {
            source.close();
            throw e;
        }
    }

    @PreDestroy
    public void close(){ source.close(); }

    private void verifySchema(){
        if(!"hiddenauto_dev".equals(jdbc.queryForObject("SELECT DATABASE()",String.class)))
            throw new IllegalStateException("V2 테스트는 hiddenauto_dev 전용입니다. WWW에서 활성화하지 마세요.");
        String actual=jdbc.queryForObject("SELECT CURRENT_USER()",String.class);
        if(actual==null || !"hiddenauto_v2".equalsIgnoreCase(actual.split("@",2)[0]))
            throw new IllegalStateException("V2 전용 계정과 실제 접속 계정이 다릅니다.");
        for(String table:V2Tables.TABLES) jdbc.queryForList("select 1 from tb_v2_"+table.substring(3)+" limit 0");
        for(String extra : java.util.List.of("mutex","wallet","intent","asset","order_asset","bill","ledger","checkout","terms","order_origin","order_return","review","sms","opening","policy"))
            jdbc.queryForList("select 1 from tb_v2_"+extra+" limit 0");
    }

    // A V2 transaction must never take its queue lock on the live member or company.
    public static void lock(JdbcTemplate db,String kind,long id){
        if(!org.springframework.transaction.support.TransactionSynchronizationManager.hasResource(db.getDataSource()))
            throw new IllegalStateException("V2 트랜잭션이 필요합니다.");
        db.update("insert into tb_v2_mutex(resource_type,resource_id) values(?,?) on duplicate key update resource_id=values(resource_id)",kind,id);
        db.queryForObject("select resource_id from tb_v2_mutex where resource_type=? and resource_id=? for update",Long.class,kind,id);
    }

    public void lockQueue(long handler){lock(jdbc,"DELIVERY",handler);}
}
