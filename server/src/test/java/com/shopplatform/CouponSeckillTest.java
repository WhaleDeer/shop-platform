package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CouponSeckillTest extends BaseIntegrationTest {

    private long createSeckill(long merchantId, long spuId, long skuId, int stock, int perUserLimit, String startOffset, String endOffset) {
        return db.insert(
                "INSERT INTO seckill_activity (merchant_id, spu_id, sku_id, seckill_price, seckill_stock, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, ?, ?, 9.90, ?, ?, now() + interval '" + startOffset + "', now() + interval '" + endOffset + "', 'APPROVED')",
                merchantId, spuId, skuId, stock, perUserLimit);
    }

    @Test
    void seckillConcurrencyLimitWindowAndCancel() throws Exception {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("秒杀测试店", "seckill_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "秒杀耳机", "SECK-001", "299.00", 100);
        long spuId = ((Number) db.row("SELECT spu_id FROM sku WHERE id = ?", skuId).get("spuId")).longValue();
        long activityId = createSeckill(shop.merchantId(), spuId, skuId, 5, 1, "-1 hour", "1 day");

        List<UserFixture> users = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            users.add(createUser("seck_u" + i));
        }
        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch ready = new CountDownLatch(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<Map>>> futures = new ArrayList<>();
        for (UserFixture u : users) {
            Map<String, Object> body = Map.of("activityId", activityId, "quantity", 1, "addressId", u.addressId());
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return post("/api/orders/seckill", body, u.token());
            }));
        }
        ready.await(10, TimeUnit.SECONDS);
        start.countDown();
        int success = 0;
        int soldOut = 0;
        List<String> successOrders = new ArrayList<>();
        List<String> successTokens = new ArrayList<>();
        for (int i = 0; i < futures.size(); i++) {
            ResponseEntity<Map> resp = futures.get(i).get(20, TimeUnit.SECONDS);
            if (resp.getStatusCode().value() == 200) {
                success++;
                successOrders.add((String) data(resp).get("orderNo"));
                successTokens.add(users.get(i).token());
            } else if (resp.getStatusCode().value() == 409 && "SECKILL_SOLD_OUT".equals(errorCode(resp))) {
                soldOut++;
            }
        }
        pool.shutdown();
        assertEquals(5, success);
        assertEquals(15, soldOut);
        assertEquals(5L, db.count("SELECT sold_count FROM seckill_activity WHERE id = ?", activityId));
        assertEquals(5L, db.count("SELECT count(*) FROM trade_order_item WHERE seckill_activity_id = ?", activityId));
        assertEquals(5, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuId).get("lockedStock")).intValue());

        // 取消秒杀订单 → sold_count 回减、库存锁释放
        ResponseEntity<Map> cancel = post("/api/orders/" + successOrders.get(0) + "/cancel", null, successTokens.get(0));
        assertEquals(200, cancel.getStatusCode().value());
        assertEquals(4L, db.count("SELECT sold_count FROM seckill_activity WHERE id = ?", activityId));
        assertEquals(4, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuId).get("lockedStock")).intValue());

        // 每人限购：同一用户第二次 → 409 SECKILL_LIMIT
        long activity2 = createSeckill(shop.merchantId(), spuId, skuId, 5, 1, "-1 hour", "1 day");
        UserFixture limitUser = createUser("seck_limit_user");
        Map<String, Object> limitBody = Map.of("activityId", activity2, "quantity", 1, "addressId", limitUser.addressId());
        assertEquals(200, post("/api/orders/seckill", limitBody, limitUser.token()).getStatusCode().value());
        ResponseEntity<Map> second = post("/api/orders/seckill", limitBody, limitUser.token());
        assertEquals(409, second.getStatusCode().value());
        assertEquals("SECKILL_LIMIT", errorCode(second));
        assertEquals(1L, db.count("SELECT sold_count FROM seckill_activity WHERE id = ?", activity2));

        // 不在活动窗口 → 409
        long futureActivity = createSeckill(shop.merchantId(), spuId, skuId, 5, 1, "1 day", "2 day");
        ResponseEntity<Map> notStarted = post("/api/orders/seckill",
                Map.of("activityId", futureActivity, "quantity", 1, "addressId", limitUser.addressId()), limitUser.token());
        assertEquals(409, notStarted.getStatusCode().value());
        assertEquals(0L, db.count("SELECT sold_count FROM seckill_activity WHERE id = ?", futureActivity));
    }
}
