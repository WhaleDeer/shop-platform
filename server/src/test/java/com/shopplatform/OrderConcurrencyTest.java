package com.shopplatform;

import com.shopplatform.config.ConfigService;
import com.shopplatform.job.OrderTimeoutJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderConcurrencyTest extends BaseIntegrationTest {

    @Autowired
    private OrderTimeoutJob orderTimeoutJob;
    @Autowired
    private ConfigService configService;

    @Test
    void concurrentOrdersOnlyOneSucceeds() throws Exception {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("并发测试店", "conc_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "限量商品", "CONC-001", "100.00", 1);
        UserFixture u1 = createUser("conc_u1");
        UserFixture u2 = createUser("conc_u2");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<Map>>> futures = new java.util.ArrayList<>();
        for (UserFixture u : List.of(u1, u2)) {
            Map<String, Object> body = Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1)), "addressId", u.addressId(), "coupons", List.of());
            futures.add(pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return post("/api/orders", body, u.token());
            }));
        }
        start.countDown();
        int success = 0;
        int stockFail = 0;
        String winnerOrderNo = null;
        String winnerToken = null;
        for (int i = 0; i < futures.size(); i++) {
            ResponseEntity<Map> resp = futures.get(i).get(20, TimeUnit.SECONDS);
            if (resp.getStatusCode().value() == 200) {
                success++;
                List<?> orderNos = (List<?>) data(resp).get("orderNos");
                winnerOrderNo = (String) orderNos.get(0);
                winnerToken = i == 0 ? u1.token() : u2.token();
            } else if (resp.getStatusCode().value() == 409 && "STOCK_INSUFFICIENT".equals(errorCode(resp))) {
                stockFail++;
            }
        }
        pool.shutdown();
        assertEquals(1, success);
        assertEquals(1, stockFail);
        Map<String, Object> inv = db.row("SELECT stock, locked_stock FROM inventory WHERE sku_id = ?", skuId);
        assertEquals(1, ((Number) inv.get("stock")).intValue());
        assertEquals(1, ((Number) inv.get("lockedStock")).intValue());

        ResponseEntity<Map> cancel = post("/api/orders/" + winnerOrderNo + "/cancel", null, winnerToken);
        assertEquals(200, cancel.getStatusCode().value());
        Map<String, Object> invAfter = db.row("SELECT stock, locked_stock FROM inventory WHERE sku_id = ?", skuId);
        assertEquals(0, ((Number) invAfter.get("lockedStock")).intValue());
        assertEquals(1, ((Number) invAfter.get("stock")).intValue());
    }

    @Test
    void timeoutJobCancelsOrderAndReleasesResources() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("超时测试店", "timeout_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "超时商品", "TIME-001", "100.00", 5);
        UserFixture u = createUser("timeout_user");
        long couponId = db.insert(
                "INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, '满50减5', 'FIXED', 50.00, 5.00, 10, 1, now() - interval '1 hour', now() + interval '1 day', 'ACTIVE')",
                shop.merchantId());
        ResponseEntity<Map> claim = post("/api/user/coupons/" + couponId + "/claim", null, u.token());
        assertEquals(200, claim.getStatusCode().value());
        long userCouponId = ((Number) data(claim).get("id")).longValue();

        Map<String, Object> body = Map.of(
                "items", List.of(Map.of("skuId", skuId, "quantity", 1)),
                "addressId", u.addressId(),
                "coupons", List.of(Map.of("merchantId", shop.merchantId(), "userCouponId", userCouponId)));
        ResponseEntity<Map> created = post("/api/orders", body, u.token());
        assertEquals(200, created.getStatusCode().value());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        long orderId = ((Number) db.row("SELECT id FROM trade_order WHERE order_no = ?", orderNo).get("id")).longValue();

        assertEquals("LOCKED", db.row("SELECT status FROM user_coupon WHERE id = ?", userCouponId).get("status"));
        assertEquals(1, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuId).get("lockedStock")).intValue());
        db.insert("INSERT INTO payment (payment_no, order_id, user_id, amount, channel, status) VALUES ('PAY-TIMEOUT-1', ?, ?, 95.00, 'SIM_ALIPAY', 'PENDING')",
                orderId, u.userId());

        db.update("UPDATE platform_config SET value = '1' WHERE key = 'order_timeout_minutes'");
        configService.evictAll();
        db.update("UPDATE trade_order SET created_at = now() - interval '2 minutes' WHERE id = ?", orderId);
        orderTimeoutJob.run();

        Map<String, Object> order = db.row("SELECT status, cancel_reason FROM trade_order WHERE id = ?", orderId);
        assertEquals("CANCELLED", order.get("status"));
        assertEquals("TIMEOUT", order.get("cancelReason"));
        assertEquals(0, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuId).get("lockedStock")).intValue());
        Map<String, Object> uc = db.row("SELECT status, order_id FROM user_coupon WHERE id = ?", userCouponId);
        assertEquals("UNUSED", uc.get("status"));
        assertEquals(null, uc.get("orderId"));
        assertEquals("CLOSED", db.row("SELECT status FROM payment WHERE payment_no = 'PAY-TIMEOUT-1'").get("status"));
        assertNotNull(db.row("SELECT id FROM trade_order_log WHERE order_id = ? AND to_status = 'CANCELLED'", orderId));
        assertTrue(db.count("SELECT count(*) FROM trade_order_log WHERE order_id = ?", orderId) >= 2);
    }
}
