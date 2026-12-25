package com.shopplatform.admin;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Db;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminDashboardController {

    private final Db db;

    public AdminDashboardController(Db db) {
        this.db = db;
    }

    @GetMapping("/dashboard")
    public ApiResponse<Map<String, Object>> dashboard() {
        AuthContext.requireAdmin(false);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userCount", db.count("SELECT count(*) FROM account WHERE admin_level IS NULL"));
        result.put("pendingMerchantCount", db.count("SELECT count(*) FROM merchant WHERE status = 'PENDING'"));
        result.put("approvedMerchantCount", db.count("SELECT count(*) FROM merchant WHERE status = 'APPROVED'"));
        Map<String, Object> today = db.row(
                "SELECT count(*) AS today_orders, coalesce(sum(CASE WHEN status IN ('PAID','SHIPPED','COMPLETED') THEN pay_amount ELSE 0 END), 0) AS today_gmv "
                        + "FROM trade_order WHERE created_at >= date_trunc('day', now())");
        result.put("todayOrders", today.get("todayOrders"));
        result.put("todayGmv", today.get("todayGmv"));
        Map<String, Object> commission = db.row(
                "SELECT coalesce(sum(CASE WHEN type = 'COMMISSION' THEN -amount ELSE 0 END), 0) AS total_commission FROM merchant_ledger");
        result.put("totalCommission", commission.get("totalCommission"));
        result.put("pendingWithdrawalCount", db.count("SELECT count(*) FROM withdrawal WHERE status = 'APPLYING'"));
        result.put("pendingSeckillCount", db.count("SELECT count(*) FROM seckill_activity WHERE status = 'PENDING'"));
        Map<String, Object> rec = db.row("SELECT status, mismatch_count, item_count FROM reconciliation_batch ORDER BY biz_date DESC LIMIT 1");
        result.put("latestReconciliation", rec);
        result.put("productCount", db.count("SELECT count(*) FROM spu WHERE status = 'ON_SALE'"));
        return ApiResponse.ok(result);
    }
}
