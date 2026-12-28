package com.shopplatform.erp;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/erp/warehouses")
public class WarehouseController {

    private final Db db;

    public WarehouseController(Db db) {
        this.db = db;
    }

    public record WarehouseReq(@NotBlank String name, String code, String address, String contact, String phone, String status) {
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        Long merchantId = AuthContext.requireStaff("ERP");
        return ApiResponse.ok(db.rows("SELECT * FROM warehouse WHERE merchant_id = ? ORDER BY is_default DESC, id", merchantId));
    }

    @PostMapping
    @Audit(module = "warehouse", action = "create")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody WarehouseReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        if (req.code() == null || req.code().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "仓库编码不能为空");
        }
        if (db.count("SELECT count(*) FROM warehouse WHERE merchant_id = ? AND code = ?", merchantId, req.code().trim()) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "仓库编码已存在");
        }
        long id = db.insert("INSERT INTO warehouse (merchant_id, name, code, address, contact, phone, is_default, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, false, 'ENABLE')",
                merchantId, req.name().trim(), req.code().trim(), req.address(), req.contact(), req.phone());
        return ApiResponse.ok(db.row("SELECT * FROM warehouse WHERE id = ?", id));
    }

    @PutMapping("/{id}")
    @Audit(module = "warehouse", action = "update")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody WarehouseReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        Map<String, Object> existing = db.row("SELECT id, status FROM warehouse WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        String status = req.status() != null && !req.status().isBlank() ? req.status() : String.valueOf(existing.get("status"));
        if (!"ENABLE".equals(status) && !"DISABLE".equals(status)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "状态无效");
        }
        if ("DISABLE".equals(status) && !"DISABLE".equals(existing.get("status"))) {
            if (db.count("SELECT count(*) FROM warehouse WHERE id = ? AND is_default = true", id) > 0) {
                throw new BizException(ErrorCode.CONFLICT, "默认仓不能停用，请先切换默认仓");
            }
            Map<String, Object> inv = db.row(
                    "SELECT COALESCE(sum(stock), 0) AS stock, COALESCE(sum(locked_stock), 0) AS locked FROM inventory WHERE warehouse_id = ?", id);
            long stock = ((Number) inv.get("stock")).longValue();
            long locked = ((Number) inv.get("locked")).longValue();
            if (stock > 0 || locked > 0) {
                throw new BizException(ErrorCode.CONFLICT, "仓库仍有库存（在库 " + stock + "，锁定 " + locked + "），请先调拨或清零后再停用");
            }
        }
        db.update("UPDATE warehouse SET name = ?, address = ?, contact = ?, phone = ?, status = ?, updated_at = now() WHERE id = ?",
                req.name().trim(), req.address(), req.contact(), req.phone(), status, id);
        return ApiResponse.ok(db.row("SELECT * FROM warehouse WHERE id = ?", id));
    }

    @PostMapping("/{id}/set-default")
    @Audit(module = "warehouse", action = "set-default")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> setDefault(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        Map<String, Object> existing = db.row("SELECT id, status FROM warehouse WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        if (!"ENABLE".equals(existing.get("status"))) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "已停用的仓库不能设为默认仓");
        }
        long onSale = db.count("SELECT count(*) FROM spu WHERE merchant_id = ? AND status = 'ON_SALE'", merchantId);
        if (onSale > 0) {
            long available = db.count(
                    "SELECT COALESCE(sum(i.stock - i.locked_stock), 0) FROM inventory i JOIN sku k ON k.id = i.sku_id "
                            + "WHERE i.warehouse_id = ? AND k.merchant_id = ? AND k.status = 'ENABLE'", id, merchantId);
            if (available <= 0) {
                throw new BizException(ErrorCode.CONFLICT, "目标仓没有可售库存，切换为默认仓后商品将无法下单；请先入库或调拨库存");
            }
        }
        db.update("UPDATE warehouse SET is_default = false, updated_at = now() WHERE merchant_id = ?", merchantId);
        db.update("UPDATE warehouse SET is_default = true, updated_at = now() WHERE id = ?", id);
        return ApiResponse.ok(db.row("SELECT * FROM warehouse WHERE id = ?", id));
    }
}
