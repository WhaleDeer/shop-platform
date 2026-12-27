package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AfterSaleFlowTest extends BaseIntegrationTest {

    private record PaidOrder(ShopFixture shop, UserFixture user, long skuId, long spuId, String orderNo, long orderId, long itemId) {
    }

    private PaidOrder createPaidOrder(String suffix) {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("售后测试店" + suffix, "as_owner_" + suffix);
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "售后商品" + suffix, "AS-SKU-" + suffix, "100.00", 10);
        long spuId = ((Number) db.row("SELECT spu_id FROM sku WHERE id = ?", skuId).get("spuId")).longValue();
        UserFixture user = createUser("as_user_" + suffix);
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1)), "addressId", user.addressId(), "coupons", List.of()), user.token());
        assertEquals(200, created.getStatusCode().value());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        ResponseEntity<Map> paid = post("/api/pay/order/" + orderNo, Map.of("channel", "BALANCE"), user.token());
        assertEquals(200, paid.getStatusCode().value(), String.valueOf(paid.getBody()));
        long orderId = ((Number) db.row("SELECT id FROM trade_order WHERE order_no = ?", orderNo).get("id")).longValue();
        long itemId = ((Number) db.row("SELECT id FROM trade_order_item WHERE order_id = ?", orderId).get("id")).longValue();
        return new PaidOrder(shop, user, skuId, spuId, orderNo, orderId, itemId);
    }

    private BigDecimal userBalance(long userId) {
        return (BigDecimal) db.row("SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", userId).get("balance");
    }

    @Test
    void refundOnlyImmediateOnPaidOrder() {
        PaidOrder o = createPaidOrder("r1");
        assertEquals(0, new BigDecimal("400.00").compareTo(userBalance(o.user().userId())));
        ResponseEntity<Map> applied = post("/api/after-sales",
                Map.of("orderItemId", o.itemId(), "type", "REFUND_ONLY", "reason", "不想要了"), o.user().token());
        assertEquals(200, applied.getStatusCode().value());
        String afterSaleNo = (String) data(applied).get("afterSaleNo");
        assertEquals("APPLYING", data(applied).get("status"));
        assertEquals("100.00", data(applied).get("refundAmount"));
        // 同一 item 重复申请 → 409
        ResponseEntity<Map> dup = post("/api/after-sales",
                Map.of("orderItemId", o.itemId(), "type", "REFUND_ONLY", "reason", "重复"), o.user().token());
        assertEquals(409, dup.getStatusCode().value());
        assertEquals("AFTER_SALE_NOT_ALLOWED", errorCode(dup));

        ResponseEntity<Map> approved = post("/api/merchant/after-sales/" + afterSaleNo + "/approve", null, o.shop().ownerToken());
        assertEquals(200, approved.getStatusCode().value());
        assertEquals("REFUNDED", data(approved).get("status"));
        assertEquals(0, new BigDecimal("500.00").compareTo(userBalance(o.user().userId())));
        assertEquals(1L, db.count("SELECT count(*) FROM refund WHERE order_id = ? AND type = 'AFTER_SALE' AND amount = 100.00", o.orderId()));
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) db.row("SELECT refund_amount FROM trade_order WHERE id = ?", o.orderId()).get("refundAmount")));
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) db.row("SELECT refunded_amount FROM trade_order_item WHERE id = ?", o.itemId()).get("refundedAmount")));
        // 未发货全额仅退款：订单转 REFUNDED、释放锁定库存、不产生收入/退款账本，且发货被拦截
        assertEquals("REFUNDED", db.row("SELECT status FROM trade_order WHERE id = ?", o.orderId()).get("status"));
        Map<String, Object> inv = db.row("SELECT stock, locked_stock FROM inventory WHERE sku_id = ?", o.skuId());
        assertEquals(10, ((Number) inv.get("stock")).intValue());
        assertEquals(0, ((Number) inv.get("lockedStock")).intValue());
        assertEquals(0L, db.count("SELECT count(*) FROM merchant_ledger WHERE order_id = ?", o.orderId()));
        String erpToken = createErpStaff(o.shop().merchantId(), "as_erp_refunded", "WAREHOUSE");
        ResponseEntity<Map> shipRefunded = shipOrder(erpToken, o.orderNo());
        assertEquals(409, shipRefunded.getStatusCode().value());
        assertEquals("ORDER_STATUS_INVALID", errorCode(shipRefunded));
        // 终态再操作 → 409
        ResponseEntity<Map> again = post("/api/merchant/after-sales/" + afterSaleNo + "/approve", null, o.shop().ownerToken());
        assertEquals(409, again.getStatusCode().value());
        assertEquals("AFTER_SALE_STATUS_INVALID", errorCode(again));
        ResponseEntity<Map> cancel = post("/api/after-sales/" + afterSaleNo + "/cancel", null, o.user().token());
        assertEquals(409, cancel.getStatusCode().value());
    }

    @Test
    void returnRefundOnShippedOrderAndRejectFlow() {
        PaidOrder o = createPaidOrder("r2");
        String erpToken = createErpStaff(o.shop().merchantId(), "as_erp", "WAREHOUSE");
        assertEquals(200, shipOrder(erpToken, o.orderNo()).getStatusCode().value());
        assertEquals(9, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", o.skuId()).get("stock")).intValue());

        // SHIPPED 只允许 RETURN_REFUND
        ResponseEntity<Map> wrongType = post("/api/after-sales",
                Map.of("orderItemId", o.itemId(), "type", "REFUND_ONLY", "reason", "测试"), o.user().token());
        assertEquals(409, wrongType.getStatusCode().value());
        assertEquals("AFTER_SALE_NOT_ALLOWED", errorCode(wrongType));

        ResponseEntity<Map> applied = post("/api/after-sales",
                Map.of("orderItemId", o.itemId(), "type", "RETURN_REFUND", "reason", "质量问题"), o.user().token());
        assertEquals(200, applied.getStatusCode().value());
        String afterSaleNo = (String) data(applied).get("afterSaleNo");

        ResponseEntity<Map> approved = post("/api/merchant/after-sales/" + afterSaleNo + "/approve", null, o.shop().ownerToken());
        assertEquals(200, approved.getStatusCode().value());
        assertEquals("RETURNING", data(approved).get("status"));
        assertEquals(0, new BigDecimal("400.00").compareTo(userBalance(o.user().userId())));

        ResponseEntity<Map> shipBack = post("/api/after-sales/" + afterSaleNo + "/return-shipment",
                Map.of("company", "SF", "trackingNo", "RT123456"), o.user().token());
        assertEquals(200, shipBack.getStatusCode().value());
        assertEquals("RT123456", db.row("SELECT return_tracking_no FROM after_sale WHERE after_sale_no = ?", afterSaleNo).get("returnTrackingNo"));

        ResponseEntity<Map> received = post("/api/merchant/after-sales/" + afterSaleNo + "/confirm-received", null, o.shop().ownerToken());
        assertEquals(200, received.getStatusCode().value());
        assertEquals("REFUNDED", data(received).get("status"));
        assertEquals(10, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", o.skuId()).get("stock")).intValue());
        assertEquals(1L, db.count("SELECT count(*) FROM stock_movement WHERE sku_id = ? AND type = 'RETURN_IN' AND quantity = 1", o.skuId()));
        assertEquals(0, new BigDecimal("500.00").compareTo(userBalance(o.user().userId())));
        // 发货后未完成订单全额退货退款：不产生收入/退款账本，订单转 REFUNDED
        assertEquals("REFUNDED", db.row("SELECT status FROM trade_order WHERE id = ?", o.orderId()).get("status"));
        assertEquals(0L, db.count("SELECT count(*) FROM merchant_ledger WHERE order_id = ?", o.orderId()));

        // 拒绝流程
        PaidOrder o2 = createPaidOrder("r3");
        ResponseEntity<Map> applied2 = post("/api/after-sales",
                Map.of("orderItemId", o2.itemId(), "type", "REFUND_ONLY", "reason", "想退"), o2.user().token());
        String afterSaleNo2 = (String) data(applied2).get("afterSaleNo");
        ResponseEntity<Map> rejected = post("/api/merchant/after-sales/" + afterSaleNo2 + "/reject",
                Map.of("reason", "不符合售后条件"), o2.shop().ownerToken());
        assertEquals(200, rejected.getStatusCode().value());
        assertEquals("REJECTED", data(rejected).get("status"));
        assertEquals(409, post("/api/after-sales/" + afterSaleNo2 + "/cancel", null, o2.user().token()).getStatusCode().value());
    }

    @Test
    void partialRefundBeforeShipOnlyShipsRemainingItems() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("部分退款店", "as_partial_owner");
        long skuA = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "部分退款A", "PART-SKU-A", "100.00", 10);
        long skuB = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "部分退款B", "PART-SKU-B", "200.00", 10);
        UserFixture user = createUser("as_partial_user");
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuA, "quantity", 1), Map.of("skuId", skuB, "quantity", 1)),
                        "addressId", user.addressId(), "coupons", List.of()), user.token());
        assertEquals(200, created.getStatusCode().value(), String.valueOf(created.getBody()));
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        assertEquals(200, post("/api/pay/order/" + orderNo, Map.of("channel", "BALANCE"), user.token()).getStatusCode().value());
        long orderId = ((Number) db.row("SELECT id FROM trade_order WHERE order_no = ?", orderNo).get("id")).longValue();
        long itemA = ((Number) db.row("SELECT id FROM trade_order_item WHERE order_id = ? AND sku_id = ?", orderId, skuA).get("id")).longValue();

        // 只退 A：订单仍 PAID，A 释放锁定，B 仍锁定 1
        ResponseEntity<Map> applied = post("/api/after-sales",
                Map.of("orderItemId", itemA, "type", "REFUND_ONLY", "reason", "A 不要了"), user.token());
        String afterSaleNo = (String) data(applied).get("afterSaleNo");
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNo + "/approve", null, shop.ownerToken()).getStatusCode().value());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE id = ?", orderId).get("status"));
        assertEquals(0, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuA).get("lockedStock")).intValue());
        assertEquals(1, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuB).get("lockedStock")).intValue());
        assertEquals(0, new BigDecimal("300.00").compareTo((BigDecimal) db.row(
                "SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", user.userId()).get("balance")));

        // 发货只发未退款的 B
        String erp = createErpStaff(shop.merchantId(), "as_partial_erp", "WAREHOUSE");
        assertEquals(200, shipOrder(erp, orderNo).getStatusCode().value());
        assertEquals("SHIPPED", db.row("SELECT status FROM trade_order WHERE id = ?", orderId).get("status"));
        assertEquals(10, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", skuA).get("stock")).intValue());
        assertEquals(0, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuA).get("lockedStock")).intValue());
        assertEquals(9, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", skuB).get("stock")).intValue());
        assertEquals(0, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuB).get("lockedStock")).intValue());

        // 确认收货：只确认 B 的收入与佣金，已退 A 不再记账
        assertEquals(200, post("/api/orders/" + orderNo + "/confirm-receive", null, user.token()).getStatusCode().value());
        assertEquals("COMPLETED", db.row("SELECT status FROM trade_order WHERE id = ?", orderId).get("status"));
        assertEquals(1L, db.count("SELECT count(*) FROM merchant_ledger WHERE order_id = ? AND type = 'SALE_INCOME'", orderId));
        assertEquals(0, new BigDecimal("200.00").compareTo((BigDecimal) db.row(
                "SELECT amount FROM merchant_ledger WHERE order_id = ? AND type = 'SALE_INCOME'", orderId).get("amount")));
        assertEquals(0, new BigDecimal("190.00").compareTo((BigDecimal) db.row(
                "SELECT COALESCE(sum(amount), 0) AS s FROM merchant_ledger WHERE order_id = ?", orderId).get("s")));
    }

    @Test
    void concurrentAfterSaleApplyCreatesSingleRecord() throws Exception {
        PaidOrder o = createPaidOrder("conc");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<ResponseEntity<Map>> a = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return post("/api/after-sales", Map.of("orderItemId", o.itemId(), "type", "REFUND_ONLY", "reason", "并发1"), o.user().token());
            });
            Future<ResponseEntity<Map>> b = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return post("/api/after-sales", Map.of("orderItemId", o.itemId(), "type", "REFUND_ONLY", "reason", "并发2"), o.user().token());
            });
            assertEquals(true, ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            int ok = 0;
            int denied = 0;
            for (Future<ResponseEntity<Map>> f : new Future[]{a, b}) {
                int status = f.get(10, TimeUnit.SECONDS).getStatusCode().value();
                if (status == 200) {
                    ok++;
                } else if (status == 409) {
                    denied++;
                }
            }
            assertEquals(1, ok, "同一订单项并发申请售后只允许成功一条");
            assertEquals(1, denied);
            assertEquals(1L, db.count("SELECT count(*) FROM after_sale WHERE order_item_id = ?", o.itemId()));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void completedOrderAfterSaleWindow() {
        PaidOrder o = createPaidOrder("r4");
        String erpToken = createErpStaff(o.shop().merchantId(), "as_erp2", "WAREHOUSE");
        assertEquals(200, shipOrder(erpToken, o.orderNo()).getStatusCode().value());
        assertEquals(200, post("/api/orders/" + o.orderNo() + "/confirm-receive", null, o.user().token()).getStatusCode().value());
        // 超过 7 天 → 409
        db.update("UPDATE trade_order SET complete_time = now() - interval '8 days' WHERE id = ?", o.orderId());
        ResponseEntity<Map> expired = post("/api/after-sales",
                Map.of("orderItemId", o.itemId(), "type", "RETURN_REFUND", "reason", "超期"), o.user().token());
        assertEquals(409, expired.getStatusCode().value());
        assertEquals("AFTER_SALE_NOT_ALLOWED", errorCode(expired));
        // 期限内 → 允许 RETURN_REFUND
        db.update("UPDATE trade_order SET complete_time = now() - interval '1 day' WHERE id = ?", o.orderId());
        ResponseEntity<Map> ok = post("/api/after-sales",
                Map.of("orderItemId", o.itemId(), "type", "RETURN_REFUND", "reason", "期限内"), o.user().token());
        assertEquals(200, ok.getStatusCode().value());
        String afterSaleNo = (String) data(ok).get("afterSaleNo");
        // 已完成订单售后退款：退款扣减收入并冲回平台佣金，账本净额为 0
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNo + "/approve", null, o.shop().ownerToken()).getStatusCode().value());
        assertEquals(200, post("/api/after-sales/" + afterSaleNo + "/return-shipment",
                Map.of("company", "SF", "trackingNo", "RT-R4"), o.user().token()).getStatusCode().value());
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNo + "/confirm-received", null, o.shop().ownerToken()).getStatusCode().value());
        assertEquals("COMPLETED", db.row("SELECT status FROM trade_order WHERE id = ?", o.orderId()).get("status"));
        assertEquals(0, BigDecimal.ZERO.compareTo((BigDecimal) db.row(
                "SELECT COALESCE(sum(amount), 0) AS s FROM merchant_ledger WHERE order_id = ?", o.orderId()).get("s")));
        assertEquals(2L, db.count("SELECT count(*) FROM merchant_ledger WHERE order_id = ? AND type = 'COMMISSION'", o.orderId()));
    }
}
