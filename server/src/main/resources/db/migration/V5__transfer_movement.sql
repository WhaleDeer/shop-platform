-- 仓间调拨流水类型：TRANSFER_OUT / TRANSFER_IN
ALTER TABLE stock_movement DROP CONSTRAINT IF EXISTS stock_movement_type_check;
ALTER TABLE stock_movement
    ADD CONSTRAINT stock_movement_type_check
        CHECK (type IN ('PURCHASE_IN', 'SALE_OUT', 'RETURN_IN', 'STOCKTAKE_PROFIT', 'STOCKTAKE_LOSS',
                        'OTHER_IN', 'OTHER_OUT', 'TRANSFER_OUT', 'TRANSFER_IN'));
