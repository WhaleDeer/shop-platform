package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SecuritySimTest extends BaseIntegrationTest {

    @Test
    void crossUserPaymentAndCouponScopeAndUnauthenticated() {
        long cat = createCategoryL2();
        ShopFixture shopA = createShop("安全店A", "sec_owner_a");
        ShopFixture shopB = createShop("安全店B", "sec_owner_b");
        long skuA = createProductWithSku(shopA.merchantId(), shopA.warehouseId(), cat, "A 商品", "SEC-SKU-A", "100.00", 5);
        long skuB = createProductWithSku(shopB.merchantId(), shopB.warehouseId(), cat, "B 商品", "SEC-SKU-B", "100.00", 5);
        UserFixture userA = createUser("sec_user_a");
        UserFixture userB = createUser("sec_user_b");

        // 未登录访问订单 → 401
        assertEquals(401, get("/api/orders", null).getStatusCode().value());
        assertEquals(401, get("/api/cart", null).getStatusCode().value());

        // A 下单并拿到支付单；B 用 A 的 paymentNo 调模拟网关 → 404
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuA, "quantity", 1)), "addressId", userA.addressId(), "coupons", List.of()), userA.token());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        ResponseEntity<Map> payInit = post("/api/pay/order/" + orderNo, Map.of("channel", "SIM_ALIPAY"), userA.token());
        String paymentNo = (String) data(payInit).get("paymentNo");
        ResponseEntity<Map> hijack = post("/api/pay/sim/trades",
                Map.of("bizType", "PAYMENT", "bizNo", paymentNo, "result", "SUCCESS"), userB.token());
        assertEquals(404, hijack.getStatusCode().value());
        // B 查 A 的支付单 → 404
        assertEquals(404, get("/api/pay/" + paymentNo, userB.token()).getStatusCode().value());
        // B 查 A 的订单 → 404
        assertEquals(404, get("/api/orders/" + orderNo, userB.token()).getStatusCode().value());
        // B 取消 A 的订单 → 404
        assertEquals(404, post("/api/orders/" + orderNo + "/cancel", null, userB.token()).getStatusCode().value());

        // 商家券被用于别家订单 → 409 COUPON_INVALID
        long couponA = db.insert(
                "INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, 'A店券', 'FIXED', 50.00, 5.00, 10, 1, now() - interval '1 hour', now() + interval '1 day', 'ACTIVE')",
                shopA.merchantId());
        ResponseEntity<Map> claim = post("/api/user/coupons/" + couponA + "/claim", null, userB.token());
        long userCouponId = ((Number) data(claim).get("id")).longValue();
        ResponseEntity<Map> misuse = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuB, "quantity", 1)),
                        "addressId", userB.addressId(),
                        "coupons", List.of(Map.of("merchantId", shopB.merchantId(), "userCouponId", userCouponId))),
                userB.token());
        assertEquals(409, misuse.getStatusCode().value());
        assertEquals("COUPON_INVALID", errorCode(misuse));
        // 券未被锁定，仍为 UNUSED
        assertEquals("UNUSED", db.row("SELECT status FROM user_coupon WHERE id = ?", userCouponId).get("status"));
        // 用于正确店铺 → 成功
        ResponseEntity<Map> okUse = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuA, "quantity", 1)),
                        "addressId", userB.addressId(),
                        "coupons", List.of(Map.of("merchantId", shopA.merchantId(), "userCouponId", userCouponId))),
                userB.token());
        assertEquals(200, okUse.getStatusCode().value());
        assertEquals("LOCKED", db.row("SELECT status FROM user_coupon WHERE id = ?", userCouponId).get("status"));
    }
}
