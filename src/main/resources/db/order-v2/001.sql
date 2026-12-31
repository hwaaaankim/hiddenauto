USE hiddenauto_dev;
-- Run manually once before enabling V2. No change to existing tables or rows.
CREATE TABLE IF NOT EXISTS tb_v2_order_origin (
 order_id BIGINT PRIMARY KEY,
 first_task_id BIGINT NOT NULL,
 source_kind VARCHAR(16) NOT NULL,
 recorded_at DATETIME(6) NOT NULL,
 INDEX ix_v2_receipt(first_task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS tb_v2_order_return (
 order_id BIGINT PRIMARY KEY,
 company_id BIGINT NOT NULL,
 member_id BIGINT NOT NULL,
 reason VARCHAR(500) NOT NULL,
 requested_at DATETIME(6) NOT NULL,
 state VARCHAR(16) NOT NULL,
 reviewer_id BIGINT,
 reviewed_at DATETIME(6),
 response_text VARCHAR(500),
 INDEX ix_v2_review(state,requested_at,order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
