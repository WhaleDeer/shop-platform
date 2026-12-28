package com.shopplatform.erp;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/erp")
public class InventoryController {

    private final Db db;
    private final InventoryService inventoryService;

    public InventoryController(Db db, InventoryService inventoryService) {
        this.db = db;
        this.inventoryService = inventoryService;
    }

    public record BinCodeReq(String binCode) {
    }

    public record AdjustReq(@NotNull Long warehouseId, @NotNull Long skuId, @NotBlank String type,
                            @NotNull @Min(1) Integer quantity, String remark) {
    }

    public record WarnStockReq(@NotNull @Min(0) Integer warnStock) {
    }

    public record TransferReq(@NotNull Long fromWarehouseId, @NotNull Long toWarehouseId, @NotNull Long skuId,
                              @NotNull @Min(1) Integer quantity, String remark) {
    }

    @GetMapping("/inventory")
    public ApiResponse<PageResult<Map<String, Object>>> inventory(@RequestParam(required = false) Long warehouseId,
                                                                  @RequestParam(required = false) String keyword,
                                                                  @RequestParam(required = false) Boolean lowStockOnly,
                                                                  @RequestParam(defaultValue = "1") int page,
                                                                  @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("ERP");
        StringBuilder where = new StringBuilder(
                " FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id JOIN sku k ON k.id = i.sku_id JOIN spu s ON s.id = k.spu_id WHERE i.merchant_id = ? ");
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        if (warehouseId != null) {
            where.append(" AND i.warehouse_id = ? ");
            params.add(warehouseId);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (k.name ILIKE ? OR k.sku_code ILIKE ? OR s.name ILIKE ?) ");
            String kw = "%" + keyword.trim() + "%";
            params.add(kw);
            params.add(kw);
            params.add(kw);
        }
        if (Boolean.TRUE.equals(lowStockOnly)) {
            where.append(" AND k.warn_stock > 0 AND i.stock - i.locked_stock <= k.warn_stock ");
        }
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows(
                "SELECT i.id, i.warehouse_id, w.name AS warehouse_name, i.sku_id, k.sku_code, k.name AS sku_name, s.name AS spu_name, "
                        + "i.stock, i.locked_stock, (i.stock - i.locked_stock) AS available_stock, i.bin_code, k.warn_stock, k.price "
                        + where + " ORDER BY i.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @PutMapping("/inventory/{id}/bin-code")
    @Audit(module = "inventory", action = "bin-code")
    public ApiResponse<Map<String, Object>> updateBinCode(@PathVariable Long id, @RequestBody BinCodeReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        int updated = db.update("UPDATE inventory SET bin_code = ?, updated_at = now() WHERE id = ? AND merchant_id = ?",
                req.binCode(), id, merchantId);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "库存记录不存在");
        }
        return ApiResponse.ok(db.row("SELECT * FROM inventory WHERE id = ?", id));
    }

    @GetMapping("/skus")
    public ApiResponse<List<Map<String, Object>>> skus() {
        Long merchantId = AuthContext.requireStaff("ERP");
        return ApiResponse.ok(db.rows(
                "SELECT k.id AS sku_id, k.sku_code, k.name AS sku_name, s.name AS spu_name, k.status "
                        + "FROM sku k JOIN spu s ON s.id = k.spu_id WHERE k.merchant_id = ? ORDER BY k.id DESC", merchantId));
    }

    @GetMapping("/inventory/options")
    public ApiResponse<List<Map<String, Object>>> inventoryOptions(@RequestParam Long warehouseId) {
        Long merchantId = AuthContext.requireStaff("ERP");
        if (db.count("SELECT count(*) FROM warehouse WHERE id = ? AND merchant_id = ?", warehouseId, merchantId) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        return ApiResponse.ok(db.rows(
                "SELECT k.id AS sku_id, k.sku_code, k.name AS sku_name, s.name AS spu_name, COALESCE(i.stock, 0) AS stock "
                        + "FROM sku k JOIN spu s ON s.id = k.spu_id "
                        + "LEFT JOIN inventory i ON i.sku_id = k.id AND i.warehouse_id = ? "
                        + "WHERE k.merchant_id = ? ORDER BY k.id DESC", warehouseId, merchantId));
    }

    @GetMapping("/inventory/alerts")
    public ApiResponse<List<Map<String, Object>>> alerts() {
        Long merchantId = AuthContext.requireStaff("ERP");
        return ApiResponse.ok(db.rows(
                "SELECT i.id, i.warehouse_id, w.name AS warehouse_name, i.sku_id, k.sku_code, k.name AS sku_name, s.name AS spu_name, "
                        + "i.stock, i.locked_stock, (i.stock - i.locked_stock) AS available_stock, k.warn_stock, i.bin_code "
                        + "FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id JOIN sku k ON k.id = i.sku_id JOIN spu s ON s.id = k.spu_id "
                        + "WHERE i.merchant_id = ? AND k.warn_stock > 0 AND i.stock - i.locked_stock <= k.warn_stock ORDER BY (i.stock - i.locked_stock)", merchantId));
    }

    @GetMapping("/inventory/movements")
    public ApiResponse<PageResult<Map<String, Object>>> movements(@RequestParam(required = false) Long skuId,
                                                                  @RequestParam(required = false) Long warehouseId,
                                                                  @RequestParam(required = false) String type,
                                                                  @RequestParam(defaultValue = "1") int page,
                                                                  @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("ERP");
        StringBuilder where = new StringBuilder(
                " FROM stock_movement m JOIN sku k ON k.id = m.sku_id JOIN warehouse w ON w.id = m.warehouse_id WHERE m.merchant_id = ? ");
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        if (skuId != null) {
            where.append(" AND m.sku_id = ? ");
            params.add(skuId);
        }
        if (warehouseId != null) {
            where.append(" AND m.warehouse_id = ? ");
            params.add(warehouseId);
        }
        if (type != null && !type.isBlank()) {
            where.append(" AND m.type = ? ");
            params.add(type);
        }
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows(
                "SELECT m.*, k.sku_code, k.name AS sku_name, w.name AS warehouse_name " + where
                        + " ORDER BY m.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @PostMapping("/inventory/transfer")
    @Audit(module = "inventory", action = "transfer")
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> transfer(@Valid @RequestBody TransferReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        if (req.fromWarehouseId().equals(req.toWarehouseId())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "源仓库和目标仓库不能相同");
        }
        Map<String, Object> from = db.row("SELECT id, status FROM warehouse WHERE id = ? AND merchant_id = ?", req.fromWarehouseId(), merchantId);
        Map<String, Object> to = db.row("SELECT id, status FROM warehouse WHERE id = ? AND merchant_id = ?", req.toWarehouseId(), merchantId);
        if (from == null || to == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        if (!"ENABLE".equals(from.get("status")) || !"ENABLE".equals(to.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "已停用的仓库不能参与调拨");
        }
        if (db.count("SELECT count(*) FROM sku WHERE id = ? AND merchant_id = ?", req.skuId(), merchantId) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在");
        }
        long operatorId = AuthContext.requireLogin().accountId();
        inventoryService.applyMovement(req.fromWarehouseId(), merchantId, req.skuId(), "TRANSFER_OUT", -req.quantity(),
                "TRANSFER", null, operatorId, req.remark());
        inventoryService.applyMovement(req.toWarehouseId(), merchantId, req.skuId(), "TRANSFER_IN", req.quantity(),
                "TRANSFER", null, operatorId, req.remark());
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("skuId", req.skuId());
        result.put("fromWarehouseId", req.fromWarehouseId());
        result.put("toWarehouseId", req.toWarehouseId());
        result.put("quantity", req.quantity());
        return ApiResponse.ok(result);
    }

    @PostMapping("/inventory/adjust")
    @Audit(module = "inventory", action = "adjust")
    public ApiResponse<Map<String, Object>> adjust(@Valid @RequestBody AdjustReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        if (!"OTHER_IN".equals(req.type()) && !"OTHER_OUT".equals(req.type())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "调整类型仅支持 OTHER_IN / OTHER_OUT");
        }
        Map<String, Object> warehouse = db.row("SELECT id, status FROM warehouse WHERE id = ? AND merchant_id = ?", req.warehouseId(), merchantId);
        if (warehouse == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        if (!"ENABLE".equals(warehouse.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仓库已停用，不能调整库存；请先启用仓库");
        }
        Map<String, Object> sku = db.row("SELECT id FROM sku WHERE id = ? AND merchant_id = ?", req.skuId(), merchantId);
        if (sku == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在");
        }
        int signedQty = "OTHER_IN".equals(req.type()) ? req.quantity() : -req.quantity();
        Map<String, Object> movement = inventoryService.applyMovement(req.warehouseId(), merchantId, req.skuId(), req.type(),
                signedQty, "ADJUST", null, AuthContext.requireLogin().accountId(), req.remark());
        return ApiResponse.ok(movement);
    }

    @PutMapping("/skus/{id}/warn-stock")
    @Audit(module = "inventory", action = "warn-stock")
    public ApiResponse<Void> updateWarnStock(@PathVariable Long id, @Valid @RequestBody WarnStockReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        int updated = db.update("UPDATE sku SET warn_stock = ?, updated_at = now() WHERE id = ? AND merchant_id = ?",
                req.warnStock(), id, merchantId);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在");
        }
        return ApiResponse.ok();
    }
}
