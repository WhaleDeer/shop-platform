package com.shopplatform.merchant;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/merchant")
public class MerchantController {

    private final Db db;

    public MerchantController(Db db) {
        this.db = db;
    }

    public record ProfileReq(String shopName, String logoUrl, String description, String notice,
                             String contactName, String contactPhone) {
    }

    public record OpenStatusReq(@NotNull Boolean open) {
    }

    @GetMapping("/profile")
    public ApiResponse<Map<String, Object>> profile() {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(db.row("SELECT id, shop_name, logo_url, description, notice, contact_name, contact_phone, business_license_url, "
                + "status, reject_reason, commission_rate, open_status, owner_account_id, created_at FROM merchant WHERE id = ?", merchantId));
    }

    @PutMapping("/profile")
    @Audit(module = "merchant", action = "update-profile")
    public ApiResponse<Map<String, Object>> updateProfile(@RequestBody ProfileReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        if (req.shopName() != null && !req.shopName().isBlank()) {
            db.update("UPDATE merchant SET shop_name = ?, updated_at = now() WHERE id = ?", req.shopName().trim(), merchantId);
        }
        db.update("UPDATE merchant SET logo_url = coalesce(?, logo_url), description = coalesce(?, description), notice = coalesce(?, notice), "
                        + "contact_name = coalesce(?, contact_name), contact_phone = coalesce(?, contact_phone), updated_at = now() WHERE id = ?",
                req.logoUrl(), req.description(), req.notice(), req.contactName(), req.contactPhone(), merchantId);
        return profile();
    }

    @PutMapping("/open-status")
    @Audit(module = "merchant", action = "open-status")
    public ApiResponse<Map<String, Object>> openStatus(@Valid @RequestBody OpenStatusReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        db.update("UPDATE merchant SET open_status = ?, updated_at = now() WHERE id = ?", req.open() ? "OPEN" : "CLOSED", merchantId);
        return profile();
    }

    @GetMapping("/dashboard")
    public ApiResponse<Map<String, Object>> dashboard() {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        Map<String, Object> today = db.row(
                "SELECT count(*) AS today_orders, coalesce(sum(CASE WHEN status IN ('PAID','SHIPPED','COMPLETED') THEN pay_amount ELSE 0 END), 0) AS today_sales "
                        + "FROM trade_order WHERE merchant_id = ? AND created_at >= date_trunc('day', now())", merchantId);
        long pendingShip = db.count("SELECT count(*) FROM trade_order WHERE merchant_id = ? AND status = 'PAID'", merchantId);
        long pendingAfterSale = db.count("SELECT count(*) FROM after_sale a JOIN trade_order o ON o.id = a.order_id "
                + "WHERE o.merchant_id = ? AND a.status IN ('APPLYING','RETURNING')", merchantId);
        long lowStock = db.count("SELECT count(*) FROM inventory i JOIN sku k ON k.id = i.sku_id "
                + "WHERE i.merchant_id = ? AND k.warn_stock > 0 AND i.stock - i.locked_stock <= k.warn_stock", merchantId);
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("todayOrders", today.get("todayOrders"));
        result.put("todaySales", today.get("todaySales"));
        result.put("pendingShip", pendingShip);
        result.put("pendingAfterSale", pendingAfterSale);
        result.put("lowStockCount", lowStock);
        return ApiResponse.ok(result);
    }
}
