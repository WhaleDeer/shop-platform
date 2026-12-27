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

    public record WarehouseReq(@NotBlank String name, String code, String address, String contact, String phone) {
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
        Map<String, Object> existing = db.row("SELECT id FROM warehouse WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        db.update("UPDATE warehouse SET name = ?, address = ?, contact = ?, phone = ?, updated_at = now() WHERE id = ?",
                req.name().trim(), req.address(), req.contact(), req.phone(), id);
        return ApiResponse.ok(db.row("SELECT * FROM warehouse WHERE id = ?", id));
    }

    @PostMapping("/{id}/set-default")
    @Audit(module = "warehouse", action = "set-default")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> setDefault(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "WAREHOUSE");
        Map<String, Object> existing = db.row("SELECT id FROM warehouse WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "仓库不存在");
        }
        db.update("UPDATE warehouse SET is_default = false, updated_at = now() WHERE merchant_id = ?", merchantId);
        db.update("UPDATE warehouse SET is_default = true, updated_at = now() WHERE id = ?", id);
        return ApiResponse.ok(db.row("SELECT * FROM warehouse WHERE id = ?", id));
    }
}
