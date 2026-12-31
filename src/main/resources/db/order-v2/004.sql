USE hiddenauto_dev;
CREATE TABLE IF NOT EXISTS tb_v2_asset (
 id VARCHAR(36) PRIMARY KEY,original_name VARCHAR(240) NOT NULL,content_type VARCHAR(100) NOT NULL,
 file_size BIGINT NOT NULL,disk_name VARCHAR(80) UNIQUE NOT NULL,created_by VARCHAR(100) NOT NULL,
 created_at DATETIME(6) NOT NULL, INDEX ix_v2_asset_actor(created_by,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_order_asset (
 order_id BIGINT NOT NULL,asset_id VARCHAR(36) NOT NULL,PRIMARY KEY(order_id,asset_id),
 INDEX ix_v2_attachment(asset_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_mutex (
 resource_type VARCHAR(16) NOT NULL, resource_id BIGINT NOT NULL,
 PRIMARY KEY(resource_type,resource_id)
) ENGINE=InnoDB;
-- Independent queue slots per driver, calendar date and section position.
CREATE UNIQUE INDEX IF NOT EXISTS uk_v2_delivery_slot
 ON tb_v2_delivery_order_index(delivery_handler_id,delivery_date,order_index);
