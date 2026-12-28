package com.shopplatform.erp;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import com.shopplatform.trade.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/erp")
public class ShipmentController {

    private final Db db;
    private final InventoryService inventoryService;
    private final OrderService orderService;

    public ShipmentController(Db db, InventoryService inventoryService, OrderService orderService) {
        this.db = db;
        this.inventoryService = inventoryService;
        this.orderService = orderService;
    }

    public record ShipReq(@NotBlank String orderNo, @NotBlank String logisticsCompanyCode, @NotBlank String trackingNo) {
    }

    @GetMapping("/shipments/pending")
    public ApiResponse<PageResult<Map<String, Object>>> pending(@RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("ERP");
        long total = db.count("SELECT count(*) FROM trade_order WHERE merchant_id = ? AND status = 'PAID'", merchantId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT o.*, a.nickname AS buyer_nickname FROM trade_order o JOIN account a ON a.id = o.user_id "
                        + "WHERE o.merchant_id = ? AND o.status = 'PAID' ORDER BY o.pay_time ASC, o.id LIMIT ? OFFSET ?",
                merchantId, ps, (long) (p - 1) * ps);
        for (Map<String, Object> order : list) {
            order.put("items", db.rows(
                    "SELECT * FROM trade_order_item WHERE order_id = ? AND COALESCE(refunded_amount, 0) < pay_amount ORDER BY id",
                    order.get("id")));
        }
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/shipments")
    public ApiResponse<PageResult<Map<String, Object>>> shipments(@RequestParam(defaultValue = "1") int page,
                                                                  @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("ERP");
        long total = db.count("SELECT count(*) FROM shipment WHERE merchant_id = ?", merchantId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT s.*, o.status AS order_status FROM shipment s JOIN trade_order o ON o.id = s.order_id "
                        + "WHERE s.merchant_id = ? ORDER BY s.id DESC LIMIT ? OFFSET ?", merchantId, ps, (long) (p - 1) * ps);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/logistics-companies")
    public ApiResponse<List<Map<String, Object>>> logisticsCompanies() {
        AuthContext.requireStaff("ERP");
        return ApiResponse.ok(db.rows("SELECT code, name FROM logistics_company ORDER BY id"));
    }

    @PostMapping("/shipments")
    @Audit(module = "shipment", action = "ship")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> ship(@Valid @RequestBody ShipReq req) {
        Long merchantId = AuthContext.requireStaff("ERP", "WAREHOUSE");
        long operatorId = AuthContext.requireLogin().accountId();
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE order_no = ? AND merchant_id = ? FOR UPDATE", req.orderNo().trim(), merchantId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if (!"PAID".equals(order.get("status"))) {
            throw new BizException(ErrorCode.ORDER_STATUS_INVALID, "仅已支付订单可以发货");
        }
        Map<String, Object> company = db.row("SELECT code, name FROM logistics_company WHERE code = ?", req.logisticsCompanyCode().trim());
        if (company == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "物流公司无效");
        }
        long orderId = ((Number) order.get("id")).longValue();
        if (db.count("SELECT count(*) FROM after_sale WHERE order_id = ? AND status = 'APPLYING'", orderId) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该订单有待处理的售后申请，请先处理售后后再发货");
        }
        long warehouseId = ((Number) order.get("warehouseId")).longValue();
        List<Map<String, Object>> items = db.rows(
                "SELECT sku_id, quantity FROM trade_order_item WHERE order_id = ? AND COALESCE(refunded_amount, 0) < pay_amount ORDER BY sku_id",
                orderId);
        if (items.isEmpty()) {
            throw new BizException(ErrorCode.ORDER_STATUS_INVALID, "订单商品已全部退款，无法发货");
        }
        int updated = db.update("UPDATE trade_order SET status = 'SHIPPED', ship_time = now(), version = version + 1, updated_at = now() "
                + "WHERE id = ? AND status = 'PAID'", orderId);
        if (updated == 0) {
            throw new BizException(ErrorCode.ORDER_STATUS_INVALID);
        }
        long shipmentId = db.insert(
                "INSERT INTO shipment (order_id, order_no, merchant_id, warehouse_id, logistics_company_code, logistics_company_name, tracking_no, shipped_by, shipped_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, now())",
                orderId, order.get("orderNo"), merchantId, warehouseId, company.get("code"), company.get("name"),
                req.trackingNo().trim(), operatorId);
        for (Map<String, Object> item : items) {
            inventoryService.shipOut(warehouseId, merchantId, ((Number) item.get("skuId")).longValue(),
                    ((Number) item.get("quantity")).intValue(), "ORDER", String.valueOf(order.get("orderNo")), operatorId);
        }
        orderService.writeLog(orderId, "PAID", "SHIPPED", "ERP", operatorId,
                "商家发货：" + company.get("name") + " " + req.trackingNo().trim());
        return ApiResponse.ok(db.row("SELECT * FROM shipment WHERE id = ?", shipmentId));
    }
}
