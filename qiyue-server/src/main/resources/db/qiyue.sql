-- =====================================================
-- 器约 · 建库建表脚本
-- MySQL 8.0
-- 说明：所有"金额"用 decimal(10,2)；所有"状态"用 tinyint + 代码里常量
-- =====================================================

CREATE DATABASE IF NOT EXISTS qiyue DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_general_ci;
USE qiyue;

-- ---------- 1. 商家 ----------
DROP TABLE IF EXISTS shop;
CREATE TABLE shop (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    name            VARCHAR(64)  NOT NULL COMMENT '店名',
    phone           VARCHAR(20)  NOT NULL COMMENT '登录手机号',
    password        VARCHAR(128) NOT NULL COMMENT '密码（加盐 SHA-256）',
    address         VARCHAR(255) NOT NULL COMMENT '取件地址',
    contact_phone   VARCHAR(20)  DEFAULT NULL COMMENT '联系电话',
    description     VARCHAR(500) DEFAULT NULL COMMENT '店铺介绍',
    business_hours  VARCHAR(64)  DEFAULT NULL COMMENT '营业时间，只存不校验',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '1营业 0停业',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_shop_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商家';

-- ---------- 2. 会员 ----------
DROP TABLE IF EXISTS member;
CREATE TABLE member (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    nickname        VARCHAR(64)  DEFAULT NULL COMMENT '昵称',
    phone           VARCHAR(20)  NOT NULL COMMENT '手机号（登录凭据）',
    credit_level    TINYINT      NOT NULL DEFAULT 1 COMMENT '1普通 2良好 3优秀',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会员';

-- ---------- 3. 装备型号 ----------
DROP TABLE IF EXISTS item_model;
CREATE TABLE item_model (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    shop_id         BIGINT        NOT NULL COMMENT '所属店铺',
    name            VARCHAR(128)  NOT NULL COMMENT '型号名，如佳能A7M4',
    brand           VARCHAR(64)   DEFAULT NULL COMMENT '品牌',
    day_price       DECIMAL(10,2) NOT NULL COMMENT '日租金',
    deposit_amount  DECIMAL(10,2) NOT NULL COMMENT '押金',
    description     VARCHAR(500)  DEFAULT NULL,
    image           VARCHAR(255)  DEFAULT NULL,
    status          TINYINT       NOT NULL DEFAULT 1 COMMENT '1上架 0下架',
    create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_model_shop (shop_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='装备型号';

-- ---------- 4. 装备实例 ----------
DROP TABLE IF EXISTS item;
CREATE TABLE item (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    model_id        BIGINT       NOT NULL COMMENT '所属型号',
    shop_id         BIGINT       NOT NULL COMMENT '所属店铺（冗余）',
    serial_no       VARCHAR(64)  NOT NULL COMMENT '序列号，一台一个',
    item_condition  TINYINT      NOT NULL DEFAULT 2 COMMENT '1全新 2良好 3一般 4有瑕疵',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '1可租 2维修中 3停租',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_item_serial (serial_no),
    KEY idx_item_model (model_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='装备实例';

-- ---------- 5. 档期占用（核心表） ----------
DROP TABLE IF EXISTS booking_day;
CREATE TABLE booking_day (
    id              BIGINT   NOT NULL AUTO_INCREMENT,
    item_id         BIGINT   NOT NULL COMMENT '哪台机器',
    date            DATE     NOT NULL COMMENT '哪一天',
    order_id        BIGINT   DEFAULT NULL COMMENT '被哪个订单占用',
    status          TINYINT  NOT NULL DEFAULT 1 COMMENT '1已占 0空闲',
    create_time     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    -- 【关键】同一台机器同一天只能有一行，这是防超订的根基
    UNIQUE KEY uk_item_date (item_id, date),
    KEY idx_booking_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='档期占用（按天拆）';

-- ---------- 6. 租赁订单 ----------
DROP TABLE IF EXISTS rent_order;
CREATE TABLE rent_order (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    order_no        VARCHAR(64)   NOT NULL COMMENT '订单号（Redis生成）',
    member_id       BIGINT        NOT NULL COMMENT '租客',
    shop_id         BIGINT        NOT NULL COMMENT '商家',
    item_id         BIGINT        NOT NULL COMMENT '租的机器',
    start_date      DATE          NOT NULL COMMENT '起始日（含）',
    end_date        DATE          NOT NULL COMMENT '结束日（不含），半开区间',
    day_count       INT           NOT NULL COMMENT '天数',
    item_amount     DECIMAL(10,2) NOT NULL COMMENT '租金总额',
    deposit_amount  DECIMAL(10,2) NOT NULL COMMENT '押金额度',
    overdue_fee     DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '逾期费',
    status          TINYINT       NOT NULL DEFAULT 1 COMMENT '1待支付 2已支付 3使用中 4待验收 5已完成 6已取消',
    cancel_reason   VARCHAR(255)  DEFAULT NULL,
    remark          VARCHAR(255)  DEFAULT NULL,
    create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    pay_time        DATETIME      DEFAULT NULL,
    take_time       DATETIME      DEFAULT NULL,
    return_time     DATETIME      DEFAULT NULL,
    finish_time     DATETIME      DEFAULT NULL,
    update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    KEY idx_order_member (member_id),
    KEY idx_order_shop_status (shop_id, status),
    KEY idx_order_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租赁订单';

-- ---------- 7. 押金 ----------
DROP TABLE IF EXISTS deposit;
CREATE TABLE deposit (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    order_id         BIGINT        NOT NULL COMMENT '对应订单',
    amount           DECIMAL(10,2) NOT NULL COMMENT '押金总额',
    frozen_amount    DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '当前冻结中',
    deducted_amount  DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '已扣减',
    refunded_amount  DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '已退回',
    status           TINYINT       NOT NULL DEFAULT 1 COMMENT '1未冻结 2冻结中 3已解冻 4已扣减',
    freeze_time      DATETIME      DEFAULT NULL,
    settle_time      DATETIME      DEFAULT NULL,
    create_time      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    -- 一单只有一笔押金
    UNIQUE KEY uk_deposit_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='押金';

-- ---------- 8. 押金流水 ----------
DROP TABLE IF EXISTS deposit_log;
CREATE TABLE deposit_log (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    deposit_id      BIGINT        NOT NULL COMMENT '哪笔押金',
    order_id        BIGINT        NOT NULL COMMENT '对应订单（冗余）',
    type            TINYINT       NOT NULL COMMENT '1冻结 2解冻 3扣减',
    amount          DECIMAL(10,2) NOT NULL COMMENT '这一笔金额',
    idempotent_key  VARCHAR(128)  NOT NULL COMMENT '幂等键，重复插入会被唯一索引挡住',
    after_frozen    DECIMAL(10,2) DEFAULT NULL COMMENT '变动后冻结额快照',
    remark          VARCHAR(255)  DEFAULT NULL,
    create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    -- 【关键】幂等键唯一：同一次操作重复投递，第二次直接失败
    UNIQUE KEY uk_log_idempotent (idempotent_key),
    KEY idx_log_deposit (deposit_id),
    KEY idx_log_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='押金流水';

-- ---------- 9. 争议工单 ----------
DROP TABLE IF EXISTS dispute;
CREATE TABLE dispute (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    order_id        BIGINT        NOT NULL COMMENT '对应订单',
    type            TINYINT       NOT NULL COMMENT '1损坏 2逾期 3其他',
    claim_amount    DECIMAL(10,2) DEFAULT NULL COMMENT '商家索赔金额',
    agree_amount    DECIMAL(10,2) DEFAULT NULL COMMENT '最终同意金额',
    status          TINYINT       NOT NULL DEFAULT 1 COMMENT '1待定责 2协商中 3已结案',
    description     VARCHAR(500)  DEFAULT NULL COMMENT '问题描述',
    result          VARCHAR(500)  DEFAULT NULL COMMENT '结案结果',
    create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    close_time      DATETIME      DEFAULT NULL,
    update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_dispute_order (order_id),
    KEY idx_dispute_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='争议工单';

-- =====================================================
-- 初始测试数据
-- =====================================================

-- 种子商家使用随机占位哈希。联调前按 README 设置本机演示密码。
INSERT INTO shop (name, phone, password, address, contact_phone, description, business_hours, status)
VALUES ('光影租赁', '13800138000', SHA2(UUID(), 256), '郑州市金水区花园路 88 号', '13800138000', '专业摄影器材租赁', '09:00-21:00', 1);

INSERT INTO member (nickname, phone, credit_level) VALUES
('小李', '13900139000', 1),
('小王', '13900139001', 2);

INSERT INTO item_model (shop_id, name, brand, day_price, deposit_amount, description, status) VALUES
(1, '索尼 A7M4', '索尼', 120.00, 500.00, '全画幅微单，配 24-70 镜头', 1),
(1, '索尼 A7S3', '索尼', 150.00, 800.00, '视频旗舰，支持 4K120', 1),
(1, '大疆 Mini 3 Pro', '大疆', 80.00, 300.00, '便携无人机，含 3 块电池', 1);

INSERT INTO item (model_id, shop_id, serial_no, item_condition, status) VALUES
(1, 1, 'A7M4-001', 1, 1),
(1, 1, 'A7M4-002', 2, 1),
(1, 1, 'A7M4-003', 3, 2),
(2, 1, 'A7S3-001', 1, 1),
(3, 1, 'MINI3-001', 2, 1);
