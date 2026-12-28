package com.shopplatform.trade;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.common.OrderNoGenerator;
import com.shopplatform.common.PageResult;
import com.shopplatform.config.ConfigService;
import com.shopplatform.erp.InventoryService;
import com.shopplatform.payment.PaymentService;
import com.shopplatform.security.AuthContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class AfterSaleService {

    private final Db db;
    private final OrderNoGenerator noGen;
    private final ConfigService config;
    private final PaymentService paymentService;
    private final InventoryService inventoryService;
    private final ObjectMapper objectMapper;

    public AfterSaleService(Db db, OrderNoGenerator noGen, ConfigService config, PaymentService paymentService,
                            InventoryService inventoryService, ObjectMapper objectMapper) {
        this.db = db;
        this.noGen = noGen;
        this.config = config;
        this.paymentService = paymentService;
        this.inventoryService = inventoryService;
        this.objectMapper = objectMapper;
    }

    // ============ 用户申请 ============

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long userId, Long orderItemId, String type, String reason, String description, List<String> images) {
        if (!"REFUND_ONLY".equals(type) && !"RETURN_REFUND".equals(type)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "售后类型无效");
        }
        Map<String, Object> pre = db.row(
                "SELECT oi.id AS item_id, oi.order_id, o.user_id FROM trade_order_item oi JOIN trade_order o ON o.id = oi.order_id WHERE oi.id = ?",
                orderItemId);
        if (pre == null || ((Number) pre.get("userId")).longValue() != userId) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单商品不存在");
        }
        long orderId = ((Number) pre.get("orderId")).longValue();
        // 固定加锁顺序：先订单后订单项，避免并发重复申请售后
        db.row("SELECT id FROM trade_order WHERE id = ? FOR UPDATE", orderId);
        db.row("SELECT id FROM trade_order_item WHERE id = ? FOR UPDATE", orderItemId);
        Map<String, Object> item = db.row(
                "SELECT oi.*, o.user_id, o.merchant_id, o.status AS order_status, o.complete_time, o.order_no, o.warehouse_id "
                        + "FROM trade_order_item oi JOIN trade_order o ON o.id = oi.order_id WHERE oi.id = ?", orderItemId);
        if (item == null || ((Number) item.get("userId")).longValue() != userId) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单商品不存在");
        }
        if (db.count("SELECT count(*) FROM after_sale WHERE order_item_id = ? AND status IN ('APPLYING','RETURNING')", orderItemId) > 0) {
            throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "该商品存在进行中的售后");
        }
        if (MoneyUtils.nz((BigDecimal) item.get("refundedAmount")).compareTo(BigDecimal.ZERO) != 0) {
            throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "该商品已退款");
        }
        String orderStatus = String.valueOf(item.get("orderStatus"));
        int afterSaleDays = config.getInt("after_sale_days", 7);
        switch (orderStatus) {
            case "PAID" -> {
                if (!"REFUND_ONLY".equals(type)) {
                    throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "未发货订单仅支持仅退款");
                }
            }
            case "SHIPPED" -> {
                if (!"RETURN_REFUND".equals(type)) {
                    throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "已发货订单仅支持退货退款");
                }
            }
            case "COMPLETED" -> {
                if (!"RETURN_REFUND".equals(type)) {
                    throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "已完成订单仅支持退货退款");
                }
                if (db.count("SELECT count(*) FROM trade_order WHERE id = ? AND complete_time + (? * interval '1 day') >= now()", orderId, afterSaleDays) == 0) {
                    throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "已超过售后期限");
                }
            }
            default -> throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED);
        }
        String imagesJson;
        try {
            imagesJson = objectMapper.writeValueAsString(images == null ? List.of() : images);
        } catch (Exception e) {
            imagesJson = "[]";
        }
        BigDecimal refundAmount = MoneyUtils.scale((BigDecimal) item.get("payAmount"));
        String afterSaleNo = noGen.generate("AS");
        long id = db.insert(
                "INSERT INTO after_sale (after_sale_no, order_id, order_item_id, user_id, merchant_id, type, reason, description, images, refund_amount, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, 'APPLYING')",
                afterSaleNo, orderId, orderItemId, userId, item.get("merchantId"), type, reason, description, imagesJson, refundAmount);
        return db.row("SELECT * FROM after_sale WHERE id = ?", id);
    }

    public PageResult<Map<String, Object>> userList(Long userId, int page, int pageSize) {
        long total = db.count("SELECT count(*) FROM after_sale WHERE user_id = ?", userId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT a.*, o.order_no, m.shop_name, oi.spu_name, oi.sku_name, oi.sku_image FROM after_sale a "
                        + "JOIN trade_order o ON o.id = a.order_id JOIN merchant m ON m.id = a.merchant_id "
                        + "JOIN trade_order_item oi ON oi.id = a.order_item_id "
                        + "WHERE a.user_id = ? ORDER BY a.id DESC LIMIT ? OFFSET ?", userId, ps, (long) (p - 1) * ps);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> userDetail(Long userId, String afterSaleNo) {
        Map<String, Object> row = db.row(
                "SELECT a.*, o.order_no, m.shop_name, oi.spu_name, oi.sku_name, oi.sku_image, oi.unit_price, oi.quantity "
                        + "FROM after_sale a JOIN trade_order o ON o.id = a.order_id JOIN merchant m ON m.id = a.merchant_id "
                        + "JOIN trade_order_item oi ON oi.id = a.order_item_id WHERE a.after_sale_no = ? AND a.user_id = ?",
                afterSaleNo, userId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "售后单不存在");
        }
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long userId, String afterSaleNo) {
        Map<String, Object> row = db.row("SELECT * FROM after_sale WHERE after_sale_no = ? AND user_id = ? FOR UPDATE", afterSaleNo, userId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "售后单不存在");
        }
        int updated = db.update("UPDATE after_sale SET status = 'CANCELLED', updated_at = now() WHERE id = ? AND status = 'APPLYING'", row.get("id"));
        if (updated == 0) {
            throw new BizException(ErrorCode.AFTER_SALE_STATUS_INVALID);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void returnShipment(Long userId, String afterSaleNo, String company, String trackingNo) {
        Map<String, Object> row = db.row("SELECT * FROM after_sale WHERE after_sale_no = ? AND user_id = ? FOR UPDATE", afterSaleNo, userId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "售后单不存在");
        }
        if (!"RETURNING".equals(row.get("status"))) {
            throw new BizException(ErrorCode.AFTER_SALE_STATUS_INVALID);
        }
        db.update("UPDATE after_sale SET return_company = ?, return_tracking_no = ?, return_shipped_at = now(), updated_at = now() WHERE id = ?",
                company, trackingNo, row.get("id"));
    }

    // ============ 商家处理 ============

    public PageResult<Map<String, Object>> merchantList(Long merchantId, String status, int page, int pageSize) {
        StringBuilder where = new StringBuilder(
                " FROM after_sale a JOIN trade_order o ON o.id = a.order_id JOIN trade_order_item oi ON oi.id = a.order_item_id WHERE a.merchant_id = ? ");
        List<Object> params = new ArrayList<>();
        params.add(merchantId);
        if (status != null && !status.isBlank()) {
            where.append(" AND a.status = ? ");
            params.add(status);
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
                "SELECT a.*, o.order_no, oi.spu_name, oi.sku_name, oi.sku_image, oi.quantity " + where
                        + " ORDER BY a.id DESC LIMIT ? OFFSET ?", full);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> merchantDetail(Long merchantId, String afterSaleNo) {
        Map<String, Object> row = db.row(
                "SELECT a.*, o.order_no, oi.spu_name, oi.sku_name, oi.sku_image, oi.unit_price, oi.quantity, ac.login_name AS buyer_login_name, ac.nickname AS buyer_nickname "
                        + "FROM after_sale a JOIN trade_order o ON o.id = a.order_id JOIN trade_order_item oi ON oi.id = a.order_item_id "
                        + "JOIN account ac ON ac.id = a.user_id WHERE a.after_sale_no = ? AND a.merchant_id = ?", afterSaleNo, merchantId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "售后单不存在");
        }
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> approve(Long merchantId, String afterSaleNo) {
        Map<String, Object> row = lockMerchantAfterSale(merchantId, afterSaleNo);
        if (!"APPLYING".equals(row.get("status"))) {
            throw new BizException(ErrorCode.AFTER_SALE_STATUS_INVALID);
        }
        Map<String, Object> state = db.row(
                "SELECT o.status AS order_status, oi.refunded_amount FROM trade_order_item oi JOIN trade_order o ON o.id = oi.order_id WHERE oi.id = ?",
                row.get("orderItemId"));
        if (state == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单商品不存在");
        }
        String orderStatus = String.valueOf(state.get("orderStatus"));
        if ("REFUND_ONLY".equals(row.get("type"))) {
            if (!"PAID".equals(orderStatus)) {
                throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "订单已发货或已完成，仅退款仅适用于待发货订单，请拒绝后由用户重新申请退货退款");
            }
            completeRefund(row);
        } else {
            if (!"SHIPPED".equals(orderStatus) && !"COMPLETED".equals(orderStatus)) {
                throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "订单尚未发货，请拒绝后由用户选择仅退款");
            }
            db.update("UPDATE after_sale SET status = 'RETURNING', updated_at = now() WHERE id = ?", row.get("id"));
        }
        return merchantDetail(merchantId, afterSaleNo);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reject(Long merchantId, String afterSaleNo, String reason) {
        Map<String, Object> row = lockMerchantAfterSale(merchantId, afterSaleNo);
        if (!"APPLYING".equals(row.get("status"))) {
            throw new BizException(ErrorCode.AFTER_SALE_STATUS_INVALID);
        }
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "拒绝原因不能为空");
        }
        db.update("UPDATE after_sale SET status = 'REJECTED', reject_reason = ?, updated_at = now() WHERE id = ?", reason.trim(), row.get("id"));
        return merchantDetail(merchantId, afterSaleNo);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirmReceived(Long merchantId, String afterSaleNo) {
        Map<String, Object> row = lockMerchantAfterSale(merchantId, afterSaleNo);
        if (!"RETURNING".equals(row.get("status"))) {
            throw new BizException(ErrorCode.AFTER_SALE_STATUS_INVALID);
        }
        if (row.get("returnTrackingNo") == null || String.valueOf(row.get("returnTrackingNo")).isBlank()
                || row.get("returnShippedAt") == null) {
            throw new BizException(ErrorCode.AFTER_SALE_NOT_ALLOWED, "买家尚未填写退货物流，暂不能确认收货");
        }
        long orderId = ((Number) row.get("orderId")).longValue();
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE id = ? FOR UPDATE", orderId);
        Map<String, Object> item = db.row("SELECT sku_id, quantity FROM trade_order_item WHERE id = ?", row.get("orderItemId"));
        long operatorId = AuthContext.requireLogin().accountId();
        inventoryService.applyMovement(((Number) order.get("warehouseId")).longValue(), merchantId,
                ((Number) item.get("skuId")).longValue(), "RETURN_IN", ((Number) item.get("quantity")).intValue(),
                "AFTER_SALE", String.valueOf(row.get("afterSaleNo")), operatorId, "售后退货入库");
        db.update("UPDATE after_sale SET merchant_received_at = now(), updated_at = now() WHERE id = ?", row.get("id"));
        completeRefund(row);
        return merchantDetail(merchantId, afterSaleNo);
    }

    private Map<String, Object> lockMerchantAfterSale(long merchantId, String afterSaleNo) {
        Map<String, Object> row = db.row("SELECT * FROM after_sale WHERE after_sale_no = ? AND merchant_id = ? FOR UPDATE", afterSaleNo, merchantId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "售后单不存在");
        }
        return row;
    }

    private void completeRefund(Map<String, Object> afterSale) {
        long afterSaleId = ((Number) afterSale.get("id")).longValue();
        long orderId = ((Number) afterSale.get("orderId")).longValue();
        long itemId = ((Number) afterSale.get("orderItemId")).longValue();
        long merchantId = ((Number) afterSale.get("merchantId")).longValue();
        BigDecimal amount = MoneyUtils.scale((BigDecimal) afterSale.get("refundAmount"));

        // 加锁顺序：订单 → 订单项 → 支付单
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE id = ? FOR UPDATE", orderId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        Map<String, Object> item = db.row("SELECT * FROM trade_order_item WHERE id = ? FOR UPDATE", itemId);
        if (item == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单商品不存在");
        }
        BigDecimal pay = MoneyUtils.scale((BigDecimal) item.get("payAmount"));
        BigDecimal alreadyRefunded = MoneyUtils.nz((BigDecimal) item.get("refundedAmount"));
        if (alreadyRefunded.compareTo(BigDecimal.ZERO) != 0 || amount.compareTo(pay) != 0) {
            throw new BizException(ErrorCode.AFTER_SALE_STATUS_INVALID, "商品已退款或退款金额异常");
        }
        String orderStatus = String.valueOf(order.get("status"));
        boolean wasCompleted = "COMPLETED".equals(orderStatus);

        Map<String, Object> payment = db.row(
                "SELECT * FROM payment WHERE order_id = ? AND status = 'SUCCESS' AND refunded_amount < amount ORDER BY id LIMIT 1 FOR UPDATE",
                orderId);
        if (payment == null) {
            throw new BizException(ErrorCode.CONFLICT, "找不到可退款的支付单");
        }
        paymentService.refund(payment, amount, "AFTER_SALE", itemId, afterSaleId, "售后退款：" + afterSale.get("reason"));
        db.update("UPDATE trade_order SET refund_amount = refund_amount + ?, updated_at = now() WHERE id = ?", amount, orderId);
        db.update("UPDATE trade_order_item SET refunded_amount = refunded_amount + ? WHERE id = ?", amount, itemId);

        if (wasCompleted) {
            // 已完成订单已确认过收入与佣金：退款扣减收入，并冲回对应平台佣金
            db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, after_sale_id, remark) "
                            + "VALUES (?, 'REFUND_DEDUCT', ?, ?, ?, ?, ?)",
                    merchantId, amount.negate(), orderId, itemId, afterSaleId, "售后退款扣减");
            BigDecimal commissionSum = MoneyUtils.nz((BigDecimal) db.row(
                    "SELECT COALESCE(sum(amount), 0) AS s FROM merchant_ledger WHERE order_item_id = ? AND type = 'COMMISSION'",
                    itemId).get("s"));
            if (commissionSum.compareTo(BigDecimal.ZERO) < 0) {
                db.insert("INSERT INTO merchant_ledger (merchant_id, type, amount, order_id, order_item_id, after_sale_id, remark) "
                                + "VALUES (?, 'COMMISSION', ?, ?, ?, ?, ?)",
                        merchantId, commissionSum.negate(), orderId, itemId, afterSaleId, "售后退款冲回平台佣金");
            }
        } else if ("PAID".equals(orderStatus)) {
            // 未发货订单退款：释放下单时锁定的库存（在库数量不变）
            long warehouseId = ((Number) order.get("warehouseId")).longValue();
            long skuId = ((Number) item.get("skuId")).longValue();
            int quantity = ((Number) item.get("quantity")).intValue();
            inventoryService.releaseLocked(warehouseId, skuId, quantity);
            Object seckillId = item.get("seckillActivityId");
            if (seckillId != null) {
                db.update("UPDATE seckill_activity SET sold_count = sold_count - ?, updated_at = now() WHERE id = ? AND sold_count >= ?",
                        quantity, ((Number) seckillId).longValue(), quantity);
            }
        }

        long remaining = db.count(
                "SELECT count(*) FROM trade_order_item WHERE order_id = ? AND COALESCE(refunded_amount, 0) < pay_amount", orderId);
        if (remaining == 0 && ("PAID".equals(orderStatus) || "SHIPPED".equals(orderStatus))) {
            int closed = db.update(
                    "UPDATE trade_order SET status = 'REFUNDED', version = version + 1, updated_at = now() WHERE id = ? AND status = ?",
                    orderId, orderStatus);
            if (closed > 0) {
                db.update("UPDATE payment SET status = 'CLOSED', updated_at = now() WHERE order_id = ? AND status = 'PENDING'", orderId);
                db.insert("INSERT INTO trade_order_log (order_id, from_status, to_status, operator_type, operator_id, remark) "
                        + "VALUES (?, ?, 'REFUNDED', 'MERCHANT', ?, '售后退款完成，订单关闭')",
                        orderId, orderStatus, merchantId);
            }
        }
        db.update("UPDATE after_sale SET status = 'REFUNDED', refunded_at = now(), updated_at = now() WHERE id = ?", afterSaleId);
    }
}
