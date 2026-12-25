package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.shopplatform.job.CouponExpireJob;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CouponTest extends BaseIntegrationTest {

    @Autowired
    private CouponExpireJob couponExpireJob;

    private long createCoupon(int totalCount, int perUserLimit, String startOffset, String endOffset) {
        return db.insert("INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (NULL, '测试券', 'FIXED', 10.00, 5.00, ?, ?, now() + interval '" + startOffset + "', now() + interval '" + endOffset + "', 'ACTIVE')",
                totalCount, perUserLimit);
    }

    @Test
    void concurrentClaimLimitedToTotalCount() throws Exception {
        long couponId = createCoupon(5, 1, "-1 hour", "1 day");
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String loginName = "claimer" + i;
            createAccountFast(loginName);
            tokens.add(login(loginName, "User@123456"));
        }
        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch ready = new CountDownLatch(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<Map>>> futures = new ArrayList<>();
        for (String token : tokens) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return post("/api/user/coupons/" + couponId + "/claim", null, token);
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        int success = 0;
        int soldOut = 0;
        for (Future<ResponseEntity<Map>> f : futures) {
            ResponseEntity<Map> resp = f.get(20, TimeUnit.SECONDS);
            if (resp.getStatusCode().value() == 200) {
                success++;
            } else if (resp.getStatusCode().value() == 409 && "COUPON_SOLD_OUT".equals(errorCode(resp))) {
                soldOut++;
            }
        }
        pool.shutdown();
        assertEquals(5, success);
        assertEquals(15, soldOut);
        assertEquals(5L, db.count("SELECT issued_count FROM coupon WHERE id = ?", couponId));
        assertEquals(5L, db.count("SELECT count(*) FROM user_coupon WHERE coupon_id = ?", couponId));
    }

    @Test
    void perUserLimitWindowAndExpireJob() {
        long couponId = createCoupon(10, 1, "-1 hour", "1 day");
        createAccountFast("limituser");
        String token = login("limituser", "User@123456");
        assertEquals(200, post("/api/user/coupons/" + couponId + "/claim", null, token).getStatusCode().value());
        ResponseEntity<Map> second = post("/api/user/coupons/" + couponId + "/claim", null, token);
        assertEquals(409, second.getStatusCode().value());
        assertEquals("COUPON_LIMIT", errorCode(second));
        assertEquals(1L, db.count("SELECT count(*) FROM user_coupon WHERE coupon_id = ?", couponId));
        assertEquals(1L, db.count("SELECT issued_count FROM coupon WHERE id = ?", couponId));

        // 过期券不可领
        long expiredId = createCoupon(10, 1, "-2 day", "-1 hour");
        ResponseEntity<Map> expiredClaim = post("/api/user/coupons/" + expiredId + "/claim", null, token);
        assertEquals(409, expiredClaim.getStatusCode().value());
        assertEquals("COUPON_INVALID", errorCode(expiredClaim));
        ResponseEntity<Map> claimable = get("/api/coupons/claimable", null);
        assertEquals(200, claimable.getStatusCode().value());
        assertTrue(!claimable.getBody().toString().contains("\"id\":" + expiredId));

        // 未使用且过期 → 定时任务置 EXPIRED
        db.update("UPDATE user_coupon SET expire_at = now() - interval '1 minute' WHERE coupon_id = ?", couponId);
        couponExpireJob.run();
        assertEquals("EXPIRED", db.row("SELECT status FROM user_coupon WHERE coupon_id = ?", couponId).get("status"));
    }
}
