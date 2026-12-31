-- H2 内存库建表（MODE=MySQL），与 MySQL 生产表结构字段保持一致
DROP TABLE IF EXISTS seckill_order;
DROP TABLE IF EXISTS seckill_record;
DROP TABLE IF EXISTS seckill_sku;
DROP TABLE IF EXISTS seckill_activity;

CREATE TABLE seckill_activity (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    activity_name VARCHAR(128) NOT NULL,
    start_time    TIMESTAMP    NOT NULL,
    end_time      TIMESTAMP    NOT NULL,
    status        TINYINT      NOT NULL DEFAULT 0,
    description   VARCHAR(512),
    create_time   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE TABLE seckill_sku (
    id             BIGINT         NOT NULL AUTO_INCREMENT,
    activity_id    BIGINT         NOT NULL,
    sku_code       VARCHAR(64)    NOT NULL,
    sku_name       VARCHAR(128)   NOT NULL,
    price          DECIMAL(10, 2) NOT NULL,
    original_price DECIMAL(10, 2) NOT NULL,
    total_stock    INT            NOT NULL,
    stock          INT            NOT NULL,
    version        INT            NOT NULL DEFAULT 0,
    create_time    TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time    TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_activity_sku_code UNIQUE (activity_id, sku_code)
);

CREATE TABLE seckill_record (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    activity_id BIGINT       NOT NULL,
    sku_id      BIGINT       NOT NULL,
    user_id     VARCHAR(64)  NOT NULL,
    order_no    VARCHAR(64),
    status      TINYINT      NOT NULL DEFAULT 0,
    message_id  VARCHAR(64),
    create_time TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_record_activity_sku_user UNIQUE (activity_id, sku_id, user_id)
);

CREATE TABLE seckill_order (
    id          BIGINT         NOT NULL AUTO_INCREMENT,
    order_no    VARCHAR(64)    NOT NULL,
    activity_id BIGINT         NOT NULL,
    sku_id      BIGINT         NOT NULL,
    user_id     VARCHAR(64)    NOT NULL,
    quantity    INT            NOT NULL DEFAULT 1,
    amount      DECIMAL(10, 2) NOT NULL,
    status      TINYINT        NOT NULL DEFAULT 0,
    create_time TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    pay_time    TIMESTAMP,
    expire_time TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_order_no UNIQUE (order_no),
    CONSTRAINT uk_order_activity_sku_user UNIQUE (activity_id, sku_id, user_id)
);
