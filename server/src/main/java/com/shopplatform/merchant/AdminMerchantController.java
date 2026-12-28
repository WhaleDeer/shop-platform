package com.shopplatform.merchant;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/merchants")
public class AdminMerchantController {

    private final Db db;

    public AdminMerchantController(Db db) {
        this.db = db;
    }

    public record ReviewReq(@NotNull Boolean approve, String rejectReason) {
    }

    public record CommissionReq(@NotNull @DecimalMin("0") @DecimalMax("0.9999") BigDecimal commissionRate) {
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String status,
                                                             @RequestParam(required = false) String keyword,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        StringBuilder where = new StringBuilder(" FROM merchant m JOIN account a ON a.id = m.owner_account_id WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            where.append(" AND m.status = ? ");
            params.add(status);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (m.shop_name ILIKE ? OR a.login_name ILIKE ?) ");
            params.add("%" + keyword.trim() + "%");
            params.add("%" + keyword.trim() + "%");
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
                "SELECT m.id, m.shop_name, m.logo_url, m.description, m.contact_name, m.contact_phone, m.status, m.reject_reason, "
                        + "m.commission_rate, m.open_status, m.owner_account_id, m.created_at, a.login_name AS owner_login_name, "
                        + "(SELECT count(*) FROM merchant_staff ms WHERE ms.merchant_id = m.id) AS staff_count "
                        + where + " ORDER BY m.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        Map<String, Object> merchant = requireMerchant(id);
        merchant.put("staff", db.rows("SELECT ms.id, ms.account_id, ms.dept, ms.staff_role, ms.status, a.login_name, a.nickname "
                + "FROM merchant_staff ms JOIN account a ON a.id = ms.account_id WHERE ms.merchant_id = ? ORDER BY ms.id", id));
        return ApiResponse.ok(merchant);
    }

    @PostMapping("/{id}/review")
    @Audit(module = "merchant", action = "review")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> review(@PathVariable Long id, @Valid @RequestBody ReviewReq req) {
        AuthContext.requireAdmin(false);
        Map<String, Object> merchant = requireMerchant(id);
        if (!"PENDING".equals(merchant.get("status"))) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "仅待审核商家可以审核");
        }
        if (Boolean.TRUE.equals(req.approve())) {
            db.update("UPDATE merchant SET status = 'APPROVED', reject_reason = NULL, updated_at = now() WHERE id = ?", id);
            ensureDefaultWarehouse(id, merchant);
        } else {
            if (req.rejectReason() == null || req.rejectReason().isBlank()) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "拒绝原因不能为空");
            }
            db.update("UPDATE merchant SET status = 'REJECTED', reject_reason = ?, updated_at = now() WHERE id = ?", req.rejectReason(), id);
        }
        return ApiResponse.ok(requireMerchant(id));
    }

    @PostMapping("/{id}/commission")
    @Audit(module = "merchant", action = "commission")
    public ApiResponse<Map<String, Object>> commission(@PathVariable Long id, @Valid @RequestBody CommissionReq req) {
        AuthContext.requireAdmin(false);
        requireMerchant(id);
        db.update("UPDATE merchant SET commission_rate = ?, updated_at = now() WHERE id = ?",
                req.commissionRate().setScale(4, RoundingMode.HALF_UP), id);
        return ApiResponse.ok(requireMerchant(id));
    }

    @PostMapping("/{id}/freeze")
    @Audit(module = "merchant", action = "freeze")
    public ApiResponse<Map<String, Object>> freeze(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        Map<String, Object> merchant = requireMerchant(id);
        if (!"APPROVED".equals(merchant.get("status"))) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "仅正常营业商家可以冻结");
        }
        db.update("UPDATE merchant SET status = 'FROZEN', updated_at = now() WHERE id = ?", id);
        return ApiResponse.ok(requireMerchant(id));
    }

    @PostMapping("/{id}/unfreeze")
    @Audit(module = "merchant", action = "unfreeze")
    public ApiResponse<Map<String, Object>> unfreeze(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        Map<String, Object> merchant = requireMerchant(id);
        if (!"FROZEN".equals(merchant.get("status"))) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "仅已冻结商家可以解冻");
        }
        db.update("UPDATE merchant SET status = 'APPROVED', updated_at = now() WHERE id = ?", id);
        return ApiResponse.ok(requireMerchant(id));
    }

    private void ensureDefaultWarehouse(long merchantId, Map<String, Object> merchant) {
        if (db.count("SELECT count(*) FROM warehouse WHERE merchant_id = ? AND is_default = true", merchantId) > 0) {
            return;
        }
        Map<String, Object> existing = db.row(
                "SELECT id FROM warehouse WHERE merchant_id = ? ORDER BY (code = 'MAIN') DESC, id LIMIT 1", merchantId);
        if (existing != null) {
            db.update("UPDATE warehouse SET is_default = true, updated_at = now() WHERE id = ?", existing.get("id"));
            return;
        }
        db.insert("INSERT INTO warehouse (merchant_id, name, code, address, contact, phone, is_default, status) "
                        + "VALUES (?, '默认仓', 'MAIN', '默认仓库地址', ?, ?, true, 'ENABLE')",
                merchantId, merchant.get("contactName"), merchant.get("contactPhone"));
    }

    private Map<String, Object> requireMerchant(Long id) {
        Map<String, Object> merchant = db.row("SELECT m.*, a.login_name AS owner_login_name FROM merchant m JOIN account a ON a.id = m.owner_account_id WHERE m.id = ?", id);
        if (merchant == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商家不存在");
        }
        return merchant;
    }
}
