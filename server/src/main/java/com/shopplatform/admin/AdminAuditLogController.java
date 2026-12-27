package com.shopplatform.admin;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Db;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminAuditLogController {

    private final Db db;

    public AdminAuditLogController(Db db) {
        this.db = db;
    }

    @GetMapping("/audit-logs")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String module,
                                                             @RequestParam(required = false) String keyword,
                                                             @RequestParam(required = false) LocalDate start,
                                                             @RequestParam(required = false) LocalDate end,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        StringBuilder where = new StringBuilder(" FROM audit_log a WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
        if (module != null && !module.isBlank()) {
            where.append(" AND a.module = ? ");
            params.add(module);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (a.actor_name ILIKE ? OR a.action ILIKE ? OR CAST(a.detail AS text) ILIKE ?) ");
            String kw = "%" + keyword.trim() + "%";
            params.add(kw);
            params.add(kw);
            params.add(kw);
        }
        if (start != null) {
            where.append(" AND a.created_at >= ?::date ");
            params.add(start);
        }
        if (end != null) {
            where.append(" AND a.created_at < (?::date + interval '1 day') ");
            params.add(end);
        }
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows("SELECT a.* " + where + " ORDER BY a.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/reports/overview")
    public ApiResponse<Map<String, Object>> overview(@RequestParam(required = false) LocalDate start,
                                                     @RequestParam(required = false) LocalDate end) {
        AuthContext.requireAdmin(false);
        LocalDate e = end != null ? end : LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        LocalDate s = start != null ? start : e.minusDays(29);
        Map<String, Object> orders = db.row(
                "SELECT count(*) AS order_count, COALESCE(sum(CASE WHEN status IN ('PAID','SHIPPED','COMPLETED') THEN pay_amount ELSE 0 END), 0) AS gmv, "
                        + "COALESCE(sum(refund_amount), 0) AS refund_amount FROM trade_order WHERE created_at::date BETWEEN ? AND ?", s, e);
        Map<String, Object> commission = db.row(
                "SELECT COALESCE(sum(CASE WHEN type = 'COMMISSION' THEN -amount ELSE 0 END), 0) AS commission FROM merchant_ledger WHERE created_at::date BETWEEN ? AND ?", s, e);
        long newUsers = db.count("SELECT count(*) FROM account WHERE admin_level IS NULL AND created_at::date BETWEEN ? AND ?", s, e);
        long newMerchants = db.count("SELECT count(*) FROM merchant WHERE created_at::date BETWEEN ? AND ?", s, e);
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("start", s.toString());
        result.put("end", e.toString());
        result.put("orderCount", orders.get("orderCount"));
        result.put("gmv", orders.get("gmv"));
        result.put("refundAmount", orders.get("refundAmount"));
        result.put("commission", commission.get("commission"));
        result.put("newUsers", newUsers);
        result.put("newMerchants", newMerchants);
        return ApiResponse.ok(result);
    }
}
