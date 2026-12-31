USE hiddenauto_dev;
-- MariaDB. Apply after 001.sql, before enabling the new code.
CREATE TABLE IF NOT EXISTS tb_v2_terms (
 company_id BIGINT PRIMARY KEY, payment_kind VARCHAR(8) NOT NULL, cycle VARCHAR(8) NOT NULL,
 changed_by BIGINT NOT NULL, changed_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_checkout (
 member_id BIGINT NOT NULL, request_id VARCHAR(64) NOT NULL, company_id BIGINT NOT NULL,
 payload LONGTEXT NOT NULL, task_id BIGINT, PRIMARY KEY(member_id,request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_bill (
 order_id BIGINT PRIMARY KEY, task_id BIGINT NOT NULL, company_id BIGINT NOT NULL,
 channel VARCHAR(12) NOT NULL, payment_kind VARCHAR(8) NOT NULL,
 charge BIGINT NOT NULL, used_points INT NOT NULL DEFAULT 0, paid BIGINT NOT NULL DEFAULT 0,
 pending_fee TINYINT NOT NULL DEFAULT 0, store_method INT, shipment VARCHAR(80),
 customer_text TEXT, production_text TEXT, selection_json LONGTEXT,
 approved_at DATETIME(6), finalized_at DATETIME(6), cancelled_at DATETIME(6),
  created_at DATETIME(6) NOT NULL,
 INDEX ix_bill_company(company_id,approved_at,order_id), INDEX ix_bill_task(task_id),
 CHECK (charge>=0 AND used_points>=0 AND paid>=0 AND paid<=charge)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_ledger (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, company_id BIGINT NOT NULL, order_id BIGINT,
 event_type VARCHAR(20) NOT NULL, amount BIGINT NOT NULL, actor BIGINT, task_id BIGINT,
 ref_code VARCHAR(96) UNIQUE, note VARCHAR(500), occurred_at DATETIME(6) NOT NULL,
 INDEX ix_v2_period(company_id,occurred_at), INDEX ix_v2_bill_log(order_id,event_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
