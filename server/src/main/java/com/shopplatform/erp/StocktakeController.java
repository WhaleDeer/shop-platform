package com.shopplatform.erp;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.OrderNoGenerator;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/erp/stocktakes")
public class StocktakeController {

    private final Db db;
    private final InventoryService inventoryService;
    private final OrderNoGenerator noGen;

    public StocktakeController(Db db, InventoryService inventoryService, OrderNoGenerator noGen) {
        this.db = db;
        this.inventoryService = inventoryService;
        this.noGen = noGen;
    }

    public record CreateReq(@NotNull Long warehouseId, @NotNull List<Long> skuIds, String remark) {
    }

    public record ActualItem(@NotNull Long id, @NotNull @Min(0) Integer actualStock) {
    }

    public record UpdateReq(@NotNull @Valid List<ActualItem> items) {
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("ERP");
        long total = db.count("SELECT count(*) FROM stocktake WHERE merchant_id = ?", merchantId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT s.*, w.name AS warehouse_name, (SELECT count(*) FROM stocktake_item i WHERE i.stocktake_id = s.id) AS item_count "
                        + "FROM stocktake s JOIN warehouse w ON w.id = s.warehouse_id WHERE s.merchant_id = ? ORDER BY s.id DESC LIMIT ? OFFSET ?",
                merchantId, ps, (long) (p - 1) * ps);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @PostMapping
    @Audit(module = "stocktake", action = "create")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody CreateReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        Map<String, Object> warehouse = db.row("SELECT id, status FROM warehouse WHERE id = ? AND merchant_id = ?", req.warehouseId(), merchantId);
        if (warehouse == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        if (!"ENABLE".equals(warehouse.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仓库已停用，不能新建盘点单；请先启用仓库");
        }
        if (req.skuIds() == null || req.skuIds().isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请选择盘点 SKU");
        }
        java.util.List<Long> skuIds = req.skuIds().stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (skuIds.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请选择盘点 SKU");
        }
        for (Long skuId : skuIds) {
            if (db.count("SELECT count(*) FROM sku WHERE id = ? AND merchant_id = ?", skuId, merchantId) == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在: " + skuId);
            }
        }
        String no = noGen.generate("STK");
        long id = db.insert("INSERT INTO stocktake (stocktake_no, merchant_id, warehouse_id, status, created_by, remark) VALUES (?, ?, ?, 'DRAFT', ?, ?)",
                no, merchantId, req.warehouseId(), AuthContext.requireLogin().accountId(), req.remark());
        for (Long skuId : skuIds) {
            Map<String, Object> inv = db.row("SELECT stock FROM inventory WHERE warehouse_id = ? AND sku_id = ?", req.warehouseId(), skuId);
            int book = inv == null ? 0 : ((Number) inv.get("stock")).intValue();
            db.insert("INSERT INTO stocktake_item (stocktake_id, sku_id, book_stock) VALUES (?, ?, ?)", id, skuId, book);
        }
        return ApiResponse.ok(detail(id).getData());
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        Long merchantId = AuthContext.requireStaff("ERP");
        Map<String, Object> stocktake = requireStocktake(merchantId, id);
        stocktake.put("items", db.rows(
                "SELECT i.*, k.sku_code, k.name AS sku_name, s.name AS spu_name FROM stocktake_item i JOIN sku k ON k.id = i.sku_id "
                        + "JOIN spu s ON s.id = k.spu_id WHERE i.stocktake_id = ? ORDER BY i.id", id));
        return ApiResponse.ok(stocktake);
    }

    @PutMapping("/{id}")
    @Audit(module = "stocktake", action = "update")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody UpdateReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        Map<String, Object> stocktake = requireStocktake(merchantId, id);
        if (!"DRAFT".equals(stocktake.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅草稿盘点单可以修改");
        }
        for (ActualItem item : req.items()) {
            int updated = db.update("UPDATE stocktake_item SET actual_stock = ? WHERE id = ? AND stocktake_id = ?",
                    item.actualStock(), item.id(), id);
            if (updated == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "盘点明细不存在");
            }
        }
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/complete")
    @Audit(module = "stocktake", action = "complete")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> complete(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        db.row("SELECT id FROM stocktake WHERE id = ? AND merchant_id = ? FOR UPDATE", id, merchantId);
        Map<String, Object> stocktake = requireStocktake(merchantId, id);
        if (!"DRAFT".equals(stocktake.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅草稿盘点单可以完成");
        }
        List<Map<String, Object>> items = db.rows("SELECT * FROM stocktake_item WHERE stocktake_id = ? ORDER BY id", id);
        for (Map<String, Object> item : items) {
            if (item.get("actualStock") == null) {
                throw new BizException(ErrorCode.STOCKTAKE_INCOMPLETE);
            }
        }
        long warehouseId = ((Number) stocktake.get("warehouseId")).longValue();
        long operatorId = AuthContext.requireLogin().accountId();
        for (Map<String, Object> item : items) {
            long itemId = ((Number) item.get("id")).longValue();
            long skuId = ((Number) item.get("skuId")).longValue();
            int actualStock = ((Number) item.get("actualStock")).intValue();
            Map<String, Object> inv = db.row("SELECT * FROM inventory WHERE warehouse_id = ? AND sku_id = ? FOR UPDATE", warehouseId, skuId);
            if (inv == null) {
                db.update("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock) VALUES (?, ?, ?, 0, 0)",
                        warehouseId, merchantId, skuId);
                inv = db.row("SELECT * FROM inventory WHERE warehouse_id = ? AND sku_id = ? FOR UPDATE", warehouseId, skuId);
            }
            int locked = ((Number) inv.get("lockedStock")).intValue();
            if (actualStock < locked) {
                throw new BizException(ErrorCode.CONFLICT, "实盘数量不能小于锁定库存");
            }
            int before = ((Number) inv.get("stock")).intValue();
            int moveQty = actualStock - before;
            // 差异统一以「完成时流水口径」记录，保证盘点单差异与生成的盘盈/盘亏流水一致
            db.update("UPDATE stocktake_item SET diff = ? WHERE id = ?", moveQty, itemId);
            if (moveQty != 0) {
                db.update("UPDATE inventory SET stock = ?, updated_at = now() WHERE id = ?", actualStock, inv.get("id"));
                String type = moveQty > 0 ? "STOCKTAKE_PROFIT" : "STOCKTAKE_LOSS";
                db.insert("INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, ref_type, ref_id, operator_id, remark) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'STOCKTAKE', ?, ?, ?)",
                        noGen.generate("SM"), merchantId, warehouseId, skuId, type, moveQty, before, actualStock,
                        String.valueOf(stocktake.get("stocktakeNo")), operatorId, "盘点调整");
            }
        }
        db.update("UPDATE stocktake SET status = 'COMPLETED', completed_at = now(), updated_at = now() WHERE id = ?", id);
        return detail(id);
    }

    @PostMapping("/{id}/cancel")
    @Audit(module = "stocktake", action = "cancel")
    public ApiResponse<Void> cancel(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        Map<String, Object> stocktake = requireStocktake(merchantId, id);
        if (!"DRAFT".equals(stocktake.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅草稿盘点单可以取消");
        }
        db.update("UPDATE stocktake SET status = 'CANCELLED', updated_at = now() WHERE id = ?", id);
        return ApiResponse.ok();
    }

    private Map<String, Object> requireStocktake(long merchantId, long id) {
        Map<String, Object> stocktake = db.row("SELECT s.*, w.name AS warehouse_name FROM stocktake s JOIN warehouse w ON w.id = s.warehouse_id "
                + "WHERE s.id = ? AND s.merchant_id = ?", id, merchantId);
        if (stocktake == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "盘点单不存在");
        }
        return stocktake;
    }
}
