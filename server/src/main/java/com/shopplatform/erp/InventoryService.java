package com.shopplatform.erp;

import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.OrderNoGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 库存变动唯一入口：所有入库/出库/盘点/发货都必须经过这里，保证 stock_movement 与 inventory 一致。
 */
@Service
public class InventoryService {

    private final Db db;
    private final OrderNoGenerator noGen;

    public InventoryService(Db db, OrderNoGenerator noGen) {
        this.db = db;
        this.noGen = noGen;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> applyMovement(long warehouseId, long merchantId, long skuId, String type, int signedQty,
                                             String refType, String refId, Long operatorId, String remark) {
        Map<String, Object> inv = db.row("SELECT * FROM inventory WHERE warehouse_id = ? AND sku_id = ? FOR UPDATE", warehouseId, skuId);
        if (inv == null) {
            if (signedQty < 0) {
                throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足");
            }
            long id = db.insert("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock) VALUES (?, ?, ?, 0, 0)",
                    warehouseId, merchantId, skuId);
            inv = db.row("SELECT * FROM inventory WHERE id = ? FOR UPDATE", id);
        }
        int stock = ((Number) inv.get("stock")).intValue();
        int locked = ((Number) inv.get("lockedStock")).intValue();
        int after = stock + signedQty;
        if (signedQty < 0 && stock - locked < -signedQty) {
            throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "可用库存不足");
        }
        if (after < 0 || after < locked) {
            throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足");
        }
        db.update("UPDATE inventory SET stock = ?, updated_at = now() WHERE id = ?", after, inv.get("id"));
        return insertMovement(merchantId, warehouseId, skuId, type, signedQty, stock, after, refType, refId, operatorId, remark);
    }

    /**
     * 发货出库：同时扣减在库与锁定库存（订单已锁定的数量）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void shipOut(long warehouseId, long merchantId, long skuId, int quantity, String refType, String refId, Long operatorId) {
        Map<String, Object> inv = db.row("SELECT * FROM inventory WHERE warehouse_id = ? AND sku_id = ? FOR UPDATE", warehouseId, skuId);
        if (inv == null) {
            throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足");
        }
        int stock = ((Number) inv.get("stock")).intValue();
        int locked = ((Number) inv.get("lockedStock")).intValue();
        if (stock < quantity || locked < quantity) {
            throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足");
        }
        int updated = db.update(
                "UPDATE inventory SET stock = stock - ?, locked_stock = locked_stock - ?, updated_at = now() "
                        + "WHERE warehouse_id = ? AND sku_id = ? AND stock >= ? AND locked_stock >= ?",
                quantity, quantity, warehouseId, skuId, quantity, quantity);
        if (updated == 0) {
            throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足");
        }
        insertMovement(merchantId, warehouseId, skuId, "SALE_OUT", -quantity, stock, stock - quantity, refType, refId, operatorId, "订单发货出库");
    }

    /**
     * 释放订单锁定库存（未发货订单售后退款时调用），不改动在库数量 stock。
     */
    @Transactional(rollbackFor = Exception.class)
    public void releaseLocked(long warehouseId, long skuId, int quantity) {
        int updated = db.update(
                "UPDATE inventory SET locked_stock = locked_stock - ?, updated_at = now() "
                        + "WHERE warehouse_id = ? AND sku_id = ? AND locked_stock >= ?",
                quantity, warehouseId, skuId, quantity);
        if (updated == 0) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "锁定库存异常，无法释放");
        }
    }

    private Map<String, Object> insertMovement(long merchantId, long warehouseId, long skuId, String type, int signedQty,
                                               int beforeStock, int afterStock, String refType, String refId,
                                               Long operatorId, String remark) {
        String movementNo = noGen.generate("SM");
        long id = db.insert(
                "INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, ref_type, ref_id, operator_id, remark) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                movementNo, merchantId, warehouseId, skuId, type, signedQty, beforeStock, afterStock, refType, refId, operatorId, remark);
        return db.row("SELECT * FROM stock_movement WHERE id = ?", id);
    }
}
