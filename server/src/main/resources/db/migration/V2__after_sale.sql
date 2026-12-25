CREATE TABLE after_sale (
    id BIGSERIAL PRIMARY KEY,
    after_sale_no VARCHAR(40) NOT NULL UNIQUE,
    order_id BIGINT NOT NULL REFERENCES trade_order (id),
    order_item_id BIGINT NOT NULL REFERENCES trade_order_item (id),
    user_id BIGINT NOT NULL,
    merchant_id BIGINT NOT NULL,
    type VARCHAR(16) NOT NULL CHECK (type IN ('REFUND_ONLY', 'RETURN_REFUND')),
    reason VARCHAR(255) NOT NULL,
    description TEXT,
    images JSONB NOT NULL DEFAULT '[]'::jsonb,
    refund_amount NUMERIC(14, 2) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'APPLYING' CHECK (status IN ('APPLYING', 'RETURNING', 'REFUNDED', 'REJECTED', 'CANCELLED')),
    reject_reason VARCHAR(255),
    return_company VARCHAR(64),
    return_tracking_no VARCHAR(64),
    return_shipped_at timestamptz,
    merchant_received_at timestamptz,
    refunded_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_after_sale_user ON after_sale (user_id, created_at DESC);
CREATE INDEX idx_after_sale_merchant ON after_sale (merchant_id, status, created_at DESC);
CREATE INDEX idx_after_sale_item ON after_sale (order_item_id);
