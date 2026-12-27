package com.shopplatform.payment;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Db;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/finance/reports")
public class FinanceReportController {

    private final Db db;

    public FinanceReportController(Db db) {
        this.db = db;
    }

    @GetMapping("/sales")
    public ApiResponse<List<Map<String, Object>>> sales(@RequestParam(required = false) LocalDate start,
                                                        @RequestParam(required = false) LocalDate end) {
        Long merchantId = AuthContext.requireFinance();
        LocalDate e = end != null ? end : LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        LocalDate s = start != null ? start : e.minusDays(6);
        List<Map<String, Object>> rows = db.rows(
                "WITH days AS (SELECT generate_series(?::date, ?::date, '1 day')::date AS d) "
                        + "SELECT to_char(d, 'YYYY-MM-DD') AS biz_date, "
                        + "(SELECT count(*) FROM trade_order o WHERE o.merchant_id = ? AND o.status IN ('PAID','SHIPPED','COMPLETED') AND o.pay_time::date = d) AS order_count, "
                        + "COALESCE((SELECT sum(o.pay_amount) FROM trade_order o WHERE o.merchant_id = ? AND o.status IN ('PAID','SHIPPED','COMPLETED') AND o.pay_time::date = d), 0) AS sales_amount, "
                        + "COALESCE((SELECT sum(r.amount) FROM refund r WHERE r.merchant_id = ? AND r.created_at::date = d), 0) AS refund_amount, "
                        + "COALESCE((SELECT sum(-l.amount) FROM merchant_ledger l WHERE l.merchant_id = ? AND l.type = 'COMMISSION' AND l.created_at::date = d), 0) AS commission_amount "
                        + "FROM days ORDER BY d",
                s, e, merchantId, merchantId, merchantId, merchantId);
        for (Map<String, Object> row : rows) {
            BigDecimal sales = (BigDecimal) row.get("salesAmount");
            BigDecimal refund = (BigDecimal) row.get("refundAmount");
            BigDecimal commission = (BigDecimal) row.get("commissionAmount");
            row.put("netAmount", sales.subtract(refund).subtract(commission));
        }
        return ApiResponse.ok(rows);
    }

    @GetMapping("/stock")
    public ApiResponse<List<Map<String, Object>>> stock() {
        Long merchantId = AuthContext.requireFinance();
        return ApiResponse.ok(db.rows(
                "SELECT i.id, i.warehouse_id, w.name AS warehouse_name, i.sku_id, k.sku_code, k.name AS sku_name, s.name AS spu_name, "
                        + "i.stock, i.locked_stock, (i.stock - i.locked_stock) AS available_stock, k.warn_stock, i.bin_code, "
                        + "CASE WHEN k.warn_stock > 0 AND i.stock - i.locked_stock <= k.warn_stock THEN true ELSE false END AS low_stock "
                        + "FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id JOIN sku k ON k.id = i.sku_id JOIN spu s ON s.id = k.spu_id "
                        + "WHERE i.merchant_id = ? ORDER BY low_stock DESC, i.id", merchantId));
    }

    @GetMapping("/items/top")
    public ApiResponse<List<Map<String, Object>>> topItems(@RequestParam(required = false) LocalDate start,
                                                           @RequestParam(required = false) LocalDate end,
                                                           @RequestParam(defaultValue = "20") int limit) {
        Long merchantId = AuthContext.requireFinance();
        LocalDate e = end != null ? end : LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        LocalDate s = start != null ? start : e.minusDays(29);
        int lim = Math.min(100, Math.max(1, limit));
        return ApiResponse.ok(db.rows(
                "SELECT oi.spu_id, oi.sku_id, oi.spu_name, oi.sku_name, sum(oi.quantity) AS quantity, sum(oi.pay_amount) AS sales_amount "
                        + "FROM trade_order_item oi JOIN trade_order o ON o.id = oi.order_id "
                        + "WHERE o.merchant_id = ? AND o.status IN ('PAID','SHIPPED','COMPLETED') AND o.pay_time::date BETWEEN ? AND ? "
                        + "GROUP BY oi.spu_id, oi.sku_id, oi.spu_name, oi.sku_name ORDER BY sales_amount DESC LIMIT ?",
                merchantId, s, e, lim));
    }
}
