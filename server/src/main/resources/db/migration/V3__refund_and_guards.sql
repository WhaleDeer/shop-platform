-- 售后退款后订单可进入 REFUNDED 终态；同一订单项同时只允许存在一条进行中的售后

ALTER TABLE trade_order DROP CONSTRAINT IF EXISTS trade_order_status_check;
ALTER TABLE trade_order ADD CONSTRAINT trade_order_status_check
    CHECK (status IN ('PENDING_PAY', 'PAID', 'SHIPPED', 'COMPLETED', 'CANCELLED', 'REFUNDED'));

CREATE UNIQUE INDEX IF NOT EXISTS uk_after_sale_active_item
    ON after_sale (order_item_id)
    WHERE status IN ('APPLYING', 'RETURNING');
