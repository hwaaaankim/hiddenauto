USE hiddenauto_dev;
-- V2 only. No legacy triggers or ALTER.
CREATE TABLE IF NOT EXISTS tb_v2_intent(
 id BIGINT AUTO_INCREMENT PRIMARY KEY, company_id BIGINT NOT NULL,task_id BIGINT NOT NULL,
 selected_ids TEXT NOT NULL,amount BIGINT NOT NULL, payer VARCHAR(100) NOT NULL,
 state VARCHAR(16) NOT NULL, created_at DATETIME(6) NOT NULL, actor BIGINT NOT NULL,
 bank_ref VARCHAR(96) UNIQUE, INDEX ix_request(company_id,task_id,state)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_review(
 id BIGINT AUTO_INCREMENT PRIMARY KEY, company_id BIGINT NOT NULL,order_id BIGINT NOT NULL,
 category VARCHAR(16) NOT NULL,reason VARCHAR(400) NOT NULL,state VARCHAR(16) NOT NULL,
 requested_at DATETIME(6) NOT NULL,member_id BIGINT NOT NULL, reviewer BIGINT, reviewed_at DATETIME(6),
 INDEX ix_review(order_id,state)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_sms(
 id BIGINT AUTO_INCREMENT PRIMARY KEY,company_id BIGINT NOT NULL, task_id BIGINT NOT NULL,
 recipient BIGINT NOT NULL, reason VARCHAR(80) NOT NULL, amount BIGINT NOT NULL,
 state VARCHAR(20) NOT NULL DEFAULT 'SIMULATED', created_at DATETIME(6) NOT NULL,
 INDEX ix_sms(company_id,task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS tb_v2_opening(
 company_id BIGINT PRIMARY KEY,amount BIGINT NOT NULL, paid BIGINT NOT NULL DEFAULT 0,
 CHECK(amount>=paid AND paid>=0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS tb_v2_policy(id INT PRIMARY KEY,allow_selection INT NOT NULL DEFAULT 1) ENGINE=InnoDB;
INSERT IGNORE INTO tb_v2_policy(id,allow_selection) VALUES(1,1);
