package com.shopplatform.user;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/user/merchant-applies")
public class MerchantApplyController {

    private final Db db;

    public MerchantApplyController(Db db) {
        this.db = db;
    }

    public record ApplyReq(@NotBlank String shopName, @NotBlank String contactName, @NotBlank String contactPhone,
                           String businessLicenseUrl, String description) {
    }

    @PostMapping
    @Audit(module = "merchant-apply", action = "apply")
    public ApiResponse<Map<String, Object>> apply(@Valid @RequestBody ApplyReq req) {
        Long accountId = AuthContext.requireLogin().accountId();
        long existing = db.count("SELECT count(*) FROM merchant_staff WHERE account_id = ?", accountId);
        if (existing > 0) {
            throw new BizException(ErrorCode.MERCHANT_ALREADY_EXISTS);
        }
        String rateStr = db.row("SELECT value FROM platform_config WHERE key = 'default_commission_rate'").get("value").toString();
        BigDecimal rate = new BigDecimal(rateStr);
        long merchantId = db.insert("INSERT INTO merchant (shop_name, description, contact_name, contact_phone, business_license_url, status, commission_rate, open_status, owner_account_id) "
                        + "VALUES (?, ?, ?, ?, ?, 'PENDING', ?, 'OPEN', ?)",
                req.shopName().trim(), req.description(), req.contactName().trim(), req.contactPhone().trim(),
                req.businessLicenseUrl(), rate, accountId);
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, 'MERCHANT', 'OWNER', 'ACTIVE')",
                merchantId, accountId);
        return ApiResponse.ok(mine(accountId));
    }

    @GetMapping("/mine")
    public ApiResponse<Map<String, Object>> mineCurrent() {
        Long accountId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(mine(accountId));
    }

    @PostMapping("/retry")
    @Audit(module = "merchant-apply", action = "retry")
    public ApiResponse<Map<String, Object>> retry(@RequestBody(required = false) ApplyReq req) {
        Long accountId = AuthContext.requireLogin().accountId();
        Map<String, Object> merchant = db.row(
                "SELECT m.id, m.status FROM merchant m JOIN merchant_staff ms ON ms.merchant_id = m.id WHERE ms.account_id = ?", accountId);
        if (merchant == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "未提交过入驻申请");
        }
        if (!"REJECTED".equals(merchant.get("status"))) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "仅被拒绝的申请可以重新提交");
        }
        if (req != null) {
            if (req.shopName() == null || req.shopName().isBlank() || req.contactName() == null || req.contactName().isBlank()
                    || req.contactPhone() == null || req.contactPhone().isBlank()) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "请填写店铺名称、联系人和联系电话");
            }
            db.update("UPDATE merchant SET shop_name = ?, contact_name = ?, contact_phone = ?, business_license_url = ?, description = ? WHERE id = ?",
                    req.shopName().trim(), req.contactName().trim(), req.contactPhone().trim(),
                    req.businessLicenseUrl(), req.description(), merchant.get("id"));
        }
        db.update("UPDATE merchant SET status = 'PENDING', reject_reason = NULL, updated_at = now() WHERE id = ?", merchant.get("id"));
        return ApiResponse.ok(mine(accountId));
    }

    private Map<String, Object> mine(Long accountId) {
        return db.row("SELECT m.id, m.shop_name, m.logo_url, m.description, m.contact_name, m.contact_phone, m.business_license_url, "
                + "m.status, m.reject_reason, m.commission_rate, m.open_status, m.created_at "
                + "FROM merchant m JOIN merchant_staff ms ON ms.merchant_id = m.id WHERE ms.account_id = ?", accountId);
    }
}
