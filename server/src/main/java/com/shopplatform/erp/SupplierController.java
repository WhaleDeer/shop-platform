package com.shopplatform.erp;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
@RequestMapping("/api/erp/suppliers")
public class SupplierController {

    private final Db db;

    public SupplierController(Db db) {
        this.db = db;
    }

    public record SupplierReq(@NotBlank String name, String contactName, String phone, String address, String status) {
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        Long merchantId = AuthContext.requireStaff("ERP");
        return ApiResponse.ok(db.rows("SELECT * FROM supplier WHERE merchant_id = ? ORDER BY id DESC", merchantId));
    }

    @PostMapping
    @Audit(module = "supplier", action = "create")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody SupplierReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "PURCHASER");
        long id = db.insert("INSERT INTO supplier (merchant_id, name, contact_name, phone, address, status) VALUES (?, ?, ?, ?, ?, 'ENABLE')",
                merchantId, req.name().trim(), req.contactName(), req.phone(), req.address());
        return ApiResponse.ok(db.row("SELECT * FROM supplier WHERE id = ?", id));
    }

    @PutMapping("/{id}")
    @Audit(module = "supplier", action = "update")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody SupplierReq req) {
        Long merchantId = AuthContext.requireActiveStaff("ERP", "PURCHASER");
        Map<String, Object> existing = db.row("SELECT id FROM supplier WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "供应商不存在");
        }
        String status = req.status() != null && !req.status().isBlank() ? req.status() : "ENABLE";
        if (!"ENABLE".equals(status) && !"DISABLE".equals(status)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "供应商状态无效");
        }
        db.update("UPDATE supplier SET name = ?, contact_name = ?, phone = ?, address = ?, status = ?, updated_at = now() WHERE id = ?",
                req.name().trim(), req.contactName(), req.phone(), req.address(), status, id);
        return ApiResponse.ok(db.row("SELECT * FROM supplier WHERE id = ?", id));
    }
}
