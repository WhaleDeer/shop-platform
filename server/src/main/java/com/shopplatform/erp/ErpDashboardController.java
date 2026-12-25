package com.shopplatform.erp;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Db;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/erp")
public class ErpDashboardController {

    private final Db db;

    public ErpDashboardController(Db db) {
        this.db = db;
    }

    @GetMapping("/dashboard")
    public ApiResponse<Map<String, Object>> dashboard() {
        Long merchantId = AuthContext.requireStaff("ERP");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pendingShip", db.count("SELECT count(*) FROM trade_order WHERE merchant_id = ? AND status = 'PAID'", merchantId));
        result.put("shippedCount", db.count("SELECT count(*) FROM trade_order WHERE merchant_id = ? AND status = 'SHIPPED'", merchantId));
        result.put("lowStockCount", db.count("SELECT count(*) FROM inventory i JOIN sku k ON k.id = i.sku_id "
                + "WHERE i.merchant_id = ? AND k.warn_stock > 0 AND i.stock - i.locked_stock <= k.warn_stock", merchantId));
        result.put("pendingPurchaseCount", db.count("SELECT count(*) FROM purchase_order WHERE merchant_id = ? AND status IN ('SUBMITTED','APPROVED','PARTIAL_RECEIVED')", merchantId));
        result.put("warehouseCount", db.count("SELECT count(*) FROM warehouse WHERE merchant_id = ?", merchantId));
        return ApiResponse.ok(result);
    }
}
