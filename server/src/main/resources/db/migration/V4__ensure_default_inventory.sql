-- 补齐历史 SKU 在默认仓缺失的库存行，让 ERP 库存/采购/盘点可操作
INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock)
SELECT w.id, k.merchant_id, k.id, 0, 0
FROM sku k
JOIN warehouse w ON w.merchant_id = k.merchant_id AND w.is_default = true
WHERE NOT EXISTS (
    SELECT 1 FROM inventory i WHERE i.warehouse_id = w.id AND i.sku_id = k.id
);
