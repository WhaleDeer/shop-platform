CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ============ 账号 / 商家 / 员工 ============
CREATE TABLE account (
    id BIGSERIAL PRIMARY KEY,
    login_name VARCHAR(64) NOT NULL UNIQUE,
    phone VARCHAR(20) UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    nickname VARCHAR(64) NOT NULL,
    avatar_url VARCHAR(255),
    admin_level VARCHAR(16) CHECK (admin_level IN ('SUPER', 'NORMAL')),
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE merchant (
    id BIGSERIAL PRIMARY KEY,
    shop_name VARCHAR(128) NOT NULL,
    logo_url VARCHAR(255),
    description TEXT,
    notice TEXT,
    contact_name VARCHAR(64),
    contact_phone VARCHAR(20),
    business_license_url VARCHAR(255),
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'FROZEN')),
    reject_reason VARCHAR(255),
    commission_rate NUMERIC(6, 4) NOT NULL DEFAULT 0.0500,
    open_status VARCHAR(16) NOT NULL DEFAULT 'OPEN' CHECK (open_status IN ('OPEN', 'CLOSED')),
    owner_account_id BIGINT NOT NULL UNIQUE REFERENCES account (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE merchant_staff (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    account_id BIGINT NOT NULL UNIQUE REFERENCES account (id),
    dept VARCHAR(16) NOT NULL CHECK (dept IN ('MERCHANT', 'ERP')),
    staff_role VARCHAR(16) NOT NULL CHECK (staff_role IN ('OWNER', 'OPERATOR', 'WAREHOUSE', 'PURCHASER', 'FINANCE')),
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_staff_dept_role CHECK (
        (dept = 'MERCHANT' AND staff_role IN ('OWNER', 'OPERATOR'))
        OR (dept = 'ERP' AND staff_role IN ('WAREHOUSE', 'PURCHASER', 'FINANCE'))
    )
);
CREATE INDEX idx_staff_merchant ON merchant_staff (merchant_id);

-- ============ 用户地址 / 收藏 ============
CREATE TABLE user_address (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES account (id),
    receiver VARCHAR(64) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    province VARCHAR(64) NOT NULL,
    city VARCHAR(64) NOT NULL,
    district VARCHAR(64) NOT NULL,
    detail VARCHAR(255) NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_address_user ON user_address (user_id);

CREATE TABLE user_favorite (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    spu_id BIGINT NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, spu_id)
);

-- ============ 钱包 / 流水 ============
CREATE TABLE wallet (
    id BIGSERIAL PRIMARY KEY,
    owner_type VARCHAR(16) NOT NULL CHECK (owner_type IN ('USER', 'MERCHANT')),
    owner_id BIGINT NOT NULL,
    balance NUMERIC(14, 2) NOT NULL DEFAULT 0,
    frozen NUMERIC(14, 2) NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (owner_type, owner_id)
);

CREATE TABLE wallet_transaction (
    id BIGSERIAL PRIMARY KEY,
    txn_no VARCHAR(40) NOT NULL UNIQUE,
    wallet_id BIGINT NOT NULL REFERENCES wallet (id),
    type VARCHAR(24) NOT NULL CHECK (type IN ('RECHARGE', 'PAY', 'REFUND', 'INCOME', 'WITHDRAW_FREEZE', 'WITHDRAW_REJECT')),
    amount NUMERIC(14, 2) NOT NULL,
    balance_after NUMERIC(14, 2) NOT NULL,
    ref_type VARCHAR(32),
    ref_id VARCHAR(64),
    remark VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_wallet_txn_wallet ON wallet_transaction (wallet_id, created_at DESC);

-- ============ 类目 / 商品 ============
CREATE TABLE category (
    id BIGSERIAL PRIMARY KEY,
    parent_id BIGINT REFERENCES category (id),
    name VARCHAR(64) NOT NULL,
    level INT NOT NULL CHECK (level IN (1, 2)),
    sort INT NOT NULL DEFAULT 0,
    icon_url VARCHAR(255),
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLE' CHECK (status IN ('ENABLE', 'DISABLE')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE spu (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    category_id BIGINT NOT NULL REFERENCES category (id),
    name VARCHAR(128) NOT NULL,
    subtitle VARCHAR(255),
    main_image VARCHAR(255),
    images JSONB NOT NULL DEFAULT '[]'::jsonb,
    description TEXT,
    attrs JSONB NOT NULL DEFAULT '{}'::jsonb,
    spec_def JSONB NOT NULL DEFAULT '[]'::jsonb,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ON_SALE', 'OFF_SALE')),
    sales_count INT NOT NULL DEFAULT 0,
    min_price NUMERIC(14, 2),
    max_price NUMERIC(14, 2),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_spu_name_trgm ON spu USING gin (name gin_trgm_ops);
CREATE INDEX idx_spu_category_status ON spu (category_id, status);
CREATE INDEX idx_spu_merchant_status ON spu (merchant_id, status);

CREATE TABLE sku (
    id BIGSERIAL PRIMARY KEY,
    spu_id BIGINT NOT NULL REFERENCES spu (id),
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    sku_code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL,
    specs JSONB NOT NULL DEFAULT '{}'::jsonb,
    price NUMERIC(14, 2) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLE' CHECK (status IN ('ENABLE', 'DISABLE')),
    image_url VARCHAR(255),
    warn_stock INT NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_sku_spu ON sku (spu_id);

-- ============ 仓库 / 库存 ============
CREATE TABLE warehouse (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    name VARCHAR(64) NOT NULL,
    code VARCHAR(32) NOT NULL,
    address VARCHAR(255),
    contact VARCHAR(64),
    phone VARCHAR(20),
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLE' CHECK (status IN ('ENABLE', 'DISABLE')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (merchant_id, code)
);

CREATE TABLE inventory (
    id BIGSERIAL PRIMARY KEY,
    warehouse_id BIGINT NOT NULL REFERENCES warehouse (id),
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    sku_id BIGINT NOT NULL REFERENCES sku (id),
    stock INT NOT NULL DEFAULT 0,
    locked_stock INT NOT NULL DEFAULT 0,
    bin_code VARCHAR(32),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (warehouse_id, sku_id),
    CONSTRAINT ck_inventory_nonneg CHECK (stock >= 0 AND locked_stock >= 0 AND stock >= locked_stock)
);

CREATE TABLE stock_movement (
    id BIGSERIAL PRIMARY KEY,
    movement_no VARCHAR(40) NOT NULL UNIQUE,
    merchant_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL REFERENCES warehouse (id),
    sku_id BIGINT NOT NULL REFERENCES sku (id),
    type VARCHAR(24) NOT NULL CHECK (type IN ('PURCHASE_IN', 'SALE_OUT', 'RETURN_IN', 'STOCKTAKE_PROFIT', 'STOCKTAKE_LOSS', 'OTHER_IN', 'OTHER_OUT')),
    quantity INT NOT NULL,
    before_stock INT NOT NULL,
    after_stock INT NOT NULL,
    ref_type VARCHAR(32),
    ref_id VARCHAR(64),
    operator_id BIGINT,
    remark VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_movement_wh_sku ON stock_movement (warehouse_id, sku_id);

-- ============ 采购 ============
CREATE TABLE supplier (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    name VARCHAR(128) NOT NULL,
    contact_name VARCHAR(64),
    phone VARCHAR(20),
    address VARCHAR(255),
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLE' CHECK (status IN ('ENABLE', 'DISABLE')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE purchase_order (
    id BIGSERIAL PRIMARY KEY,
    po_no VARCHAR(40) NOT NULL UNIQUE,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    supplier_id BIGINT NOT NULL REFERENCES supplier (id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouse (id),
    status VARCHAR(24) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'PARTIAL_RECEIVED', 'RECEIVED', 'CANCELLED')),
    total_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    remark VARCHAR(255),
    created_by BIGINT,
    approved_by BIGINT,
    approved_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE purchase_order_item (
    id BIGSERIAL PRIMARY KEY,
    po_id BIGINT NOT NULL REFERENCES purchase_order (id),
    sku_id BIGINT NOT NULL REFERENCES sku (id),
    quantity INT NOT NULL,
    received_quantity INT NOT NULL DEFAULT 0,
    unit_cost NUMERIC(14, 2) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- ============ 盘点 ============
CREATE TABLE stocktake (
    id BIGSERIAL PRIMARY KEY,
    stocktake_no VARCHAR(40) NOT NULL UNIQUE,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouse (id),
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'COMPLETED', 'CANCELLED')),
    created_by BIGINT,
    remark VARCHAR(255),
    completed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE stocktake_item (
    id BIGSERIAL PRIMARY KEY,
    stocktake_id BIGINT NOT NULL REFERENCES stocktake (id),
    sku_id BIGINT NOT NULL,
    book_stock INT NOT NULL,
    actual_stock INT,
    diff INT,
    remark VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- ============ 购物车 ============
CREATE TABLE cart_item (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    checked BOOLEAN NOT NULL DEFAULT TRUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, sku_id)
);

-- ============ 订单 ============
CREATE TABLE trade_order (
    id BIGSERIAL PRIMARY KEY,
    order_no VARCHAR(40) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    merchant_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING_PAY' CHECK (status IN ('PENDING_PAY', 'PAID', 'SHIPPED', 'COMPLETED', 'CANCELLED')),
    item_amount NUMERIC(14, 2) NOT NULL,
    promotion_id BIGINT,
    promotion_reduce NUMERIC(14, 2) NOT NULL DEFAULT 0,
    user_coupon_id BIGINT,
    coupon_discount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    discount_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    pay_amount NUMERIC(14, 2) NOT NULL,
    paid_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    refund_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    receiver_name VARCHAR(64) NOT NULL,
    receiver_phone VARCHAR(20) NOT NULL,
    receiver_province VARCHAR(64) NOT NULL,
    receiver_city VARCHAR(64) NOT NULL,
    receiver_district VARCHAR(64) NOT NULL,
    receiver_detail VARCHAR(255) NOT NULL,
    user_remark VARCHAR(255),
    pay_time timestamptz,
    ship_time timestamptz,
    receive_time timestamptz,
    complete_time timestamptz,
    cancel_time timestamptz,
    cancel_reason VARCHAR(24) CHECK (cancel_reason IN ('USER_CANCEL', 'TIMEOUT')),
    version INT NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_order_user ON trade_order (user_id, status, created_at DESC);
CREATE INDEX idx_order_merchant ON trade_order (merchant_id, status, created_at DESC);
CREATE INDEX idx_order_status_created ON trade_order (status, created_at);

CREATE TABLE trade_order_item (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES trade_order (id),
    spu_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    merchant_id BIGINT NOT NULL,
    spu_name VARCHAR(128) NOT NULL,
    sku_name VARCHAR(128) NOT NULL,
    sku_specs JSONB NOT NULL DEFAULT '{}'::jsonb,
    sku_image VARCHAR(255),
    unit_price NUMERIC(14, 2) NOT NULL,
    quantity INT NOT NULL,
    item_amount NUMERIC(14, 2) NOT NULL,
    discount_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    pay_amount NUMERIC(14, 2) NOT NULL,
    refunded_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    seckill_activity_id BIGINT,
    reviewed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_order_item_order ON trade_order_item (order_id);
CREATE INDEX idx_order_item_sku ON trade_order_item (sku_id);

CREATE TABLE trade_order_log (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES trade_order (id),
    from_status VARCHAR(16),
    to_status VARCHAR(16) NOT NULL,
    operator_type VARCHAR(16) NOT NULL CHECK (operator_type IN ('USER', 'MERCHANT', 'ERP', 'ADMIN', 'SYSTEM')),
    operator_id BIGINT,
    remark VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_order_log_order ON trade_order_log (order_id);

-- ============ 物流 ============
CREATE TABLE logistics_company (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(64) NOT NULL
);

CREATE TABLE shipment (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL UNIQUE REFERENCES trade_order (id),
    order_no VARCHAR(40) NOT NULL,
    merchant_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    logistics_company_code VARCHAR(32) NOT NULL,
    logistics_company_name VARCHAR(64) NOT NULL,
    tracking_no VARCHAR(64) NOT NULL,
    shipped_by BIGINT,
    shipped_at timestamptz NOT NULL DEFAULT now(),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- ============ 评价 ============
CREATE TABLE product_review (
    id BIGSERIAL PRIMARY KEY,
    order_item_id BIGINT NOT NULL UNIQUE REFERENCES trade_order_item (id),
    order_id BIGINT NOT NULL,
    spu_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    merchant_id BIGINT NOT NULL,
    rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    content TEXT,
    images JSONB NOT NULL DEFAULT '[]'::jsonb,
    anonymous BOOLEAN NOT NULL DEFAULT FALSE,
    reply_content TEXT,
    reply_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_review_spu ON product_review (spu_id, created_at DESC);
CREATE INDEX idx_review_merchant ON product_review (merchant_id, created_at DESC);

-- ============ 营销 ============
CREATE TABLE coupon (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT REFERENCES merchant (id),
    name VARCHAR(64) NOT NULL,
    type VARCHAR(16) NOT NULL CHECK (type IN ('FIXED', 'DISCOUNT')),
    threshold_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    discount_amount NUMERIC(14, 2),
    discount_rate NUMERIC(6, 4),
    max_discount_amount NUMERIC(14, 2),
    total_count INT NOT NULL,
    issued_count INT NOT NULL DEFAULT 0,
    used_count INT NOT NULL DEFAULT 0,
    per_user_limit INT NOT NULL,
    start_time timestamptz NOT NULL,
    end_time timestamptz NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'STOPPED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE user_coupon (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    coupon_id BIGINT NOT NULL REFERENCES coupon (id),
    status VARCHAR(16) NOT NULL DEFAULT 'UNUSED' CHECK (status IN ('UNUSED', 'LOCKED', 'USED', 'EXPIRED')),
    order_id BIGINT,
    received_at timestamptz NOT NULL DEFAULT now(),
    used_at timestamptz,
    expire_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_user_coupon_user ON user_coupon (user_id, status);

CREATE TABLE promotion (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    name VARCHAR(64) NOT NULL,
    threshold_amount NUMERIC(14, 2) NOT NULL,
    reduce_amount NUMERIC(14, 2) NOT NULL,
    start_time timestamptz NOT NULL,
    end_time timestamptz NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'STOPPED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE seckill_activity (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL REFERENCES merchant (id),
    spu_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    seckill_price NUMERIC(14, 2) NOT NULL,
    seckill_stock INT NOT NULL,
    sold_count INT NOT NULL DEFAULT 0,
    per_user_limit INT NOT NULL,
    start_time timestamptz NOT NULL,
    end_time timestamptz NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'STOPPED')),
    reject_reason VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- ============ 支付 / 退款 / 充值 / 模拟渠道 ============
CREATE TABLE payment (
    id BIGSERIAL PRIMARY KEY,
    payment_no VARCHAR(40) NOT NULL UNIQUE,
    order_id BIGINT NOT NULL REFERENCES trade_order (id),
    user_id BIGINT NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    channel VARCHAR(16) NOT NULL CHECK (channel IN ('BALANCE', 'SIM_ALIPAY', 'SIM_WECHAT')),
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'CLOSED')),
    channel_trade_no VARCHAR(64),
    refunded_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    paid_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_payment_order ON payment (order_id);

CREATE TABLE refund (
    id BIGSERIAL PRIMARY KEY,
    refund_no VARCHAR(40) NOT NULL UNIQUE,
    payment_id BIGINT NOT NULL REFERENCES payment (id),
    order_id BIGINT NOT NULL,
    order_item_id BIGINT,
    after_sale_id BIGINT,
    user_id BIGINT NOT NULL,
    merchant_id BIGINT,
    amount NUMERIC(14, 2) NOT NULL,
    type VARCHAR(24) NOT NULL CHECK (type IN ('AFTER_SALE', 'CANCEL_COMPENSATE')),
    reason VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_refund_payment ON refund (payment_id);

CREATE TABLE recharge (
    id BIGSERIAL PRIMARY KEY,
    recharge_no VARCHAR(40) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    channel VARCHAR(16) NOT NULL CHECK (channel IN ('SIM_ALIPAY', 'SIM_WECHAT')),
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'CLOSED')),
    channel_trade_no VARCHAR(64),
    paid_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_recharge_user ON recharge (user_id, created_at DESC);

CREATE TABLE sim_channel_trade (
    id BIGSERIAL PRIMARY KEY,
    channel VARCHAR(16) NOT NULL,
    biz_type VARCHAR(16) NOT NULL CHECK (biz_type IN ('PAYMENT', 'RECHARGE')),
    out_trade_no VARCHAR(40) NOT NULL,
    channel_trade_no VARCHAR(64) NOT NULL UNIQUE,
    amount NUMERIC(14, 2) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('SUCCESS', 'FAILED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (channel, biz_type, out_trade_no)
);

CREATE TABLE sim_channel_notify (
    id BIGSERIAL PRIMARY KEY,
    trade_id BIGINT NOT NULL UNIQUE REFERENCES sim_channel_trade (id),
    payload TEXT NOT NULL,
    signature VARCHAR(128) NOT NULL,
    timestamp BIGINT NOT NULL,
    nonce VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED')),
    attempts INT NOT NULL DEFAULT 0,
    next_retry_at timestamptz NOT NULL DEFAULT now(),
    last_error TEXT,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_notify_pending ON sim_channel_notify (status, next_retry_at);

-- ============ 商家账本 / 结算 / 提现 / 对账 ============
CREATE TABLE merchant_ledger (
    id BIGSERIAL PRIMARY KEY,
    merchant_id BIGINT NOT NULL,
    type VARCHAR(24) NOT NULL CHECK (type IN ('SALE_INCOME', 'COMMISSION', 'REFUND_DEDUCT')),
    amount NUMERIC(14, 2) NOT NULL,
    order_id BIGINT,
    order_item_id BIGINT,
    after_sale_id BIGINT,
    settlement_id BIGINT,
    remark VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_ledger_merchant ON merchant_ledger (merchant_id, settlement_id, created_at);

CREATE TABLE settlement (
    id BIGSERIAL PRIMARY KEY,
    settle_no VARCHAR(40) NOT NULL UNIQUE,
    merchant_id BIGINT NOT NULL,
    period_end DATE NOT NULL,
    gross_amount NUMERIC(14, 2) NOT NULL,
    commission_amount NUMERIC(14, 2) NOT NULL,
    refund_amount NUMERIC(14, 2) NOT NULL,
    net_amount NUMERIC(14, 2) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'CONFIRMED', 'PAID')),
    confirmed_at timestamptz,
    paid_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (merchant_id, period_end)
);

CREATE TABLE withdrawal (
    id BIGSERIAL PRIMARY KEY,
    withdraw_no VARCHAR(40) NOT NULL UNIQUE,
    merchant_id BIGINT NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    bank_name VARCHAR(64) NOT NULL,
    account_name VARCHAR(64) NOT NULL,
    account_no VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'APPLYING' CHECK (status IN ('APPLYING', 'PAID', 'REJECTED')),
    reject_reason VARCHAR(255),
    reviewed_by BIGINT,
    reviewed_at timestamptz,
    paid_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE reconciliation_batch (
    id BIGSERIAL PRIMARY KEY,
    biz_date DATE NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL CHECK (status IN ('MATCH', 'MISMATCH')),
    item_count INT NOT NULL DEFAULT 0,
    mismatch_count INT NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE reconciliation_item (
    id BIGSERIAL PRIMARY KEY,
    batch_id BIGINT NOT NULL REFERENCES reconciliation_batch (id) ON DELETE CASCADE,
    check_type VARCHAR(32) NOT NULL CHECK (check_type IN ('PAYMENT_VS_CHANNEL', 'RECHARGE_VS_CHANNEL', 'ORDER_VS_PAYMENT', 'REFUND_VS_PAYMENT', 'WALLET_BALANCE', 'SETTLEMENT', 'STOCK')),
    ref_key VARCHAR(128) NOT NULL,
    expected VARCHAR(255),
    actual VARCHAR(255),
    status VARCHAR(16) NOT NULL CHECK (status IN ('MATCH', 'MISMATCH')),
    message VARCHAR(500),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_rec_item_batch ON reconciliation_item (batch_id);

-- ============ 审计 / 配置 ============
CREATE TABLE audit_log (
    id BIGSERIAL PRIMARY KEY,
    account_id BIGINT,
    actor_name VARCHAR(64),
    merchant_id BIGINT,
    module VARCHAR(32) NOT NULL,
    action VARCHAR(64) NOT NULL,
    target_type VARCHAR(32),
    target_id VARCHAR(64),
    detail JSONB,
    ip VARCHAR(64),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_created ON audit_log (created_at DESC);
CREATE INDEX idx_audit_module ON audit_log (module);

CREATE TABLE platform_config (
    id BIGSERIAL PRIMARY KEY,
    key VARCHAR(64) NOT NULL UNIQUE,
    value VARCHAR(255) NOT NULL,
    description VARCHAR(255),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- ============ 种子 ============
INSERT INTO platform_config (key, value, description) VALUES
    ('default_commission_rate', '0.0500', '默认平台佣金率'),
    ('order_timeout_minutes', '30', '订单支付超时分钟数'),
    ('auto_complete_days', '7', '发货后自动确认收货天数'),
    ('after_sale_days', '7', '确认收货后可申请售后天数'),
    ('site_name', '鲸鹿商城', '站点名称');

INSERT INTO logistics_company (code, name) VALUES
    ('SF', '顺丰速运'),
    ('YTO', '圆通速递'),
    ('ZTO', '中通快递'),
    ('JD', '京东物流'),
    ('EMS', '邮政EMS'),
    ('OTHER', '其他');
