-- ============================================================
-- 高并发秒杀系统 MySQL 8 表结构
-- 设计要点：
--   1. seckill_record 唯一索引 (activity_id, sku_id, user_id) 兜底「一人一单」
--   2. seckill_sku.stock 配合条件更新 stock >= quantity 做数据库层防超卖
--   3. seckill_order 状态机 + expire_time 支撑超时关单与库存回补
-- ============================================================
CREATE DATABASE IF NOT EXISTS seckill DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE seckill;

DROP TABLE IF EXISTS seckill_order;
DROP TABLE IF EXISTS seckill_record;
DROP TABLE IF EXISTS seckill_sku;
DROP TABLE IF EXISTS seckill_activity;

CREATE TABLE seckill_activity (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '活动ID',
    activity_name VARCHAR(128) NOT NULL COMMENT '活动名称',
    start_time    DATETIME     NOT NULL COMMENT '开始时间',
    end_time      DATETIME     NOT NULL COMMENT '结束时间',
    status        TINYINT      NOT NULL DEFAULT 0 COMMENT '0-未开始 1-进行中 2-已结束',
    description   VARCHAR(512) DEFAULT NULL COMMENT '活动说明',
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_status_time (status, start_time, end_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀活动表';

CREATE TABLE seckill_sku (
    id             BIGINT         NOT NULL AUTO_INCREMENT COMMENT 'SKU ID',
    activity_id    BIGINT         NOT NULL COMMENT '所属活动ID',
    sku_code       VARCHAR(64)    NOT NULL COMMENT '商品编码',
    sku_name       VARCHAR(128)   NOT NULL COMMENT '商品名称',
    price          DECIMAL(10, 2) NOT NULL COMMENT '秒杀价',
    original_price DECIMAL(10, 2) NOT NULL COMMENT '原价',
    total_stock    INT            NOT NULL COMMENT '总库存（用于回补上限校验）',
    stock          INT            NOT NULL COMMENT '剩余库存',
    version        INT            NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time    DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time    DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_activity_sku_code (activity_id, sku_code),
    KEY idx_activity_id (activity_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀商品表';

CREATE TABLE seckill_record (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '流水ID',
    activity_id BIGINT       NOT NULL COMMENT '活动ID',
    sku_id      BIGINT       NOT NULL COMMENT 'SKU ID',
    user_id     VARCHAR(64)  NOT NULL COMMENT '用户ID',
    order_no    VARCHAR(64)  DEFAULT NULL COMMENT '订单号',
    status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0-待处理 1-已处理 2-已取消',
    message_id  VARCHAR(64)  DEFAULT NULL COMMENT '消息ID（用于幂等与补偿追踪）',
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_activity_sku_user (activity_id, sku_id, user_id),
    KEY idx_status_create (status, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀预扣流水表（本地消息表）';

CREATE TABLE seckill_order (
    id          BIGINT         NOT NULL AUTO_INCREMENT COMMENT '订单ID',
    order_no    VARCHAR(64)    NOT NULL COMMENT '订单号',
    activity_id BIGINT         NOT NULL COMMENT '活动ID',
    sku_id      BIGINT         NOT NULL COMMENT 'SKU ID',
    user_id     VARCHAR(64)    NOT NULL COMMENT '用户ID',
    quantity    INT            NOT NULL DEFAULT 1 COMMENT '数量',
    amount      DECIMAL(10, 2) NOT NULL COMMENT '订单金额',
    status      TINYINT        NOT NULL DEFAULT 0 COMMENT '0-待支付 1-已支付 2-已取消 3-已过期',
    create_time DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    pay_time    DATETIME       DEFAULT NULL,
    expire_time DATETIME       DEFAULT NULL COMMENT '超时关单时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    UNIQUE KEY uk_activity_sku_user (activity_id, sku_id, user_id),
    KEY idx_user_status (user_id, status),
    KEY idx_expire_status (expire_time, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀订单表';
