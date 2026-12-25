package com.shopplatform;

import com.shopplatform.payment.SimChannelService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentCallbackTest extends BaseIntegrationTest {

    @Autowired
    private SimChannelService simChannelService;

    private record OrderFixture(ShopFixture shop, UserFixture user, long skuId, long spuId, String orderNo, long orderId) {
    }

    private OrderFixture createOrder(String suffix, boolean withCoupon, String price) {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("支付测试店" + suffix, "pay_owner_" + suffix);
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "测试商品" + suffix, "PAY-SKU-" + suffix, price, 10);
        long spuId = ((Number) db.row("SELECT spu_id FROM sku WHERE id = ?", skuId).get("spuId")).longValue();
        UserFixture user = createUser("pay_user_" + suffix);
        List<Map<String, Object>> coupons = List.of();
        if (withCoupon) {
            long couponId = db.insert(
                    "INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                            + "VALUES (?, '满50减5', 'FIXED', 50.00, 5.00, 10, 1, now() - interval '1 hour', now() + interval '1 day', 'ACTIVE')",
                    shop.merchantId());
            ResponseEntity<Map> claim = post("/api/user/coupons/" + couponId + "/claim", null, user.token());
            long userCouponId = ((Number) data(claim).get("id")).longValue();
            coupons = List.of(Map.of("merchantId", shop.merchantId(), "userCouponId", userCouponId));
        }
        Map<String, Object> body = Map.of(
                "items", List.of(Map.of("skuId", skuId, "quantity", 1)),
                "addressId", user.addressId(),
                "coupons", coupons);
        ResponseEntity<Map> created = post("/api/orders", body, user.token());
        assertEquals(200, created.getStatusCode().value());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        long orderId = ((Number) db.row("SELECT id FROM trade_order WHERE order_no = ?", orderNo).get("id")).longValue();
        return new OrderFixture(shop, user, skuId, spuId, orderNo, orderId);
    }

    private String buildPayload(String bizType, String outTradeNo, String channelTradeNo, String channel,
                                String amount, String status, long timestamp, String nonce) {
        return "{\"bizType\":\"" + bizType + "\",\"outTradeNo\":\"" + outTradeNo + "\",\"channelTradeNo\":\"" + channelTradeNo
                + "\",\"channel\":\"" + channel + "\",\"amount\":\"" + amount + "\",\"status\":\"" + status
                + "\",\"timestamp\":" + timestamp + ",\"nonce\":\"" + nonce + "\"}";
    }

    private ResponseEntity<String> deliverCallback(String channel, String rawBody, String signature, long timestamp, String nonce) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Sim-Signature", signature);
        headers.set("X-Sim-Timestamp", String.valueOf(timestamp));
        headers.set("X-Sim-Nonce", nonce);
        return rest.exchange("/api/pay/callback/" + channel, HttpMethod.POST, new HttpEntity<>(rawBody, headers), String.class);
    }

    private ResponseEntity<String> sendSigned(String channel, String rawBody, long timestamp, String nonce) {
        String signature = simChannelService.sign(timestamp, nonce, rawBody);
        return deliverCallback(channel, rawBody, signature, timestamp, nonce);
    }

    private ResponseEntity<String> sendSuccess(String paymentNo, String channel, String amount, String tradeNo) {
        long ts = java.time.Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String raw = buildPayload("PAYMENT", paymentNo, tradeNo, channel, amount, "SUCCESS", ts, nonce);
        return sendSigned(channel, raw, ts, nonce);
    }

    private String initiate(OrderFixture f, String channel) {
        ResponseEntity<Map> resp = post("/api/pay/order/" + f.orderNo(), Map.of("channel", channel), f.user().token());
        assertEquals(200, resp.getStatusCode().value(), String.valueOf(resp.getBody()));
        return (String) data(resp).get("paymentNo");
    }

    @Test
    void onlinePayCallbackIdempotentAndCouponSalesOnce() {
        OrderFixture f = createOrder("t1", true, "100.00");
        String paymentNo = initiate(f, "SIM_ALIPAY");
        ResponseEntity<String> first = sendSuccess(paymentNo, "SIM_ALIPAY", "95.00", "SIMT0001");
        assertEquals(200, first.getStatusCode().value());
        assertEquals("SUCCESS", first.getBody());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));
        assertEquals(new BigDecimal("95.00"), db.row("SELECT paid_amount FROM trade_order WHERE id = ?", f.orderId()).get("paidAmount"));
        assertEquals("USED", db.row("SELECT status FROM user_coupon WHERE order_id = ?", f.orderId()).get("status"));
        assertEquals(1L, db.count("SELECT used_count FROM coupon WHERE merchant_id = ?", f.shop().merchantId()));
        assertEquals(1L, db.count("SELECT sales_count FROM spu WHERE id = ?", f.spuId()));
        assertEquals("SUCCESS", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));

        // 重复投递（新 nonce）：幂等，不重复入账
        ResponseEntity<String> second = sendSuccess(paymentNo, "SIM_ALIPAY", "95.00", "SIMT0001");
        assertEquals(200, second.getStatusCode().value());
        assertEquals(1L, db.count("SELECT sales_count FROM spu WHERE id = ?", f.spuId()));
        assertEquals(1L, db.count("SELECT used_count FROM coupon WHERE merchant_id = ?", f.shop().merchantId()));
        assertEquals(1L, db.count("SELECT count(*) FROM trade_order_log WHERE order_id = ? AND to_status = 'PAID'", f.orderId()));
        assertEquals(1L, db.count("SELECT count(*) FROM payment WHERE order_id = ? AND status = 'SUCCESS'", f.orderId()));
    }

    @Test
    void invalidSignatureExpiredTimestampAndNonceReplay() {
        OrderFixture f = createOrder("t2", false, "100.00");
        String paymentNo = initiate(f, "SIM_WECHAT");
        long ts = java.time.Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String raw = buildPayload("PAYMENT", paymentNo, "SIMT0002", "SIM_WECHAT", "100.00", "SUCCESS", ts, nonce);
        // 错误签名 → 400 且支付仍 PENDING
        ResponseEntity<String> badSig = deliverCallback("SIM_WECHAT", raw, "deadbeef", ts, nonce);
        assertEquals(400, badSig.getStatusCode().value());
        assertEquals("PENDING", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));
        // 过期时间戳 → 400
        long oldTs = ts - 400;
        String oldRaw = buildPayload("PAYMENT", paymentNo, "SIMT0002", "SIM_WECHAT", "100.00", "SUCCESS", oldTs, nonce);
        ResponseEntity<String> expired = sendSigned("SIM_WECHAT", oldRaw, oldTs, nonce);
        assertEquals(400, expired.getStatusCode().value());
        assertEquals("PENDING", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));
        // 有效 FAILED 回调 → 支付 FAILED
        String failRaw = buildPayload("PAYMENT", paymentNo, "SIMT0002", "SIM_WECHAT", "100.00", "FAILED", ts, nonce);
        assertEquals("SUCCESS", sendSigned("SIM_WECHAT", failRaw, ts, nonce).getBody());
        assertEquals("FAILED", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));
        // 同 nonce 重放（即使换成 SUCCESS）→ 200 SUCCESS 但不处理
        String replayRaw = buildPayload("PAYMENT", paymentNo, "SIMT0002", "SIM_WECHAT", "100.00", "SUCCESS", ts, nonce);
        ResponseEntity<String> replay = sendSigned("SIM_WECHAT", replayRaw, ts, nonce);
        assertEquals(200, replay.getStatusCode().value());
        assertEquals("SUCCESS", replay.getBody());
        assertEquals("FAILED", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));
        assertEquals("PENDING_PAY", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));
    }

    @Test
    void simTradeFailureThenRetrySuccess() {
        OrderFixture f = createOrder("t3", false, "100.00");
        String paymentNo1 = initiate(f, "SIM_ALIPAY");
        ResponseEntity<Map> failTrade = post("/api/pay/sim/trades",
                Map.of("bizType", "PAYMENT", "bizNo", paymentNo1, "result", "FAIL"), f.user().token());
        assertEquals(200, failTrade.getStatusCode().value());
        assertEquals("FAILED", data(failTrade).get("status"));
        String tradeNo1 = (String) data(failTrade).get("channelTradeNo");
        // 重复调用返回已有 trade
        ResponseEntity<Map> again = post("/api/pay/sim/trades",
                Map.of("bizType", "PAYMENT", "bizNo", paymentNo1, "result", "SUCCESS"), f.user().token());
        assertEquals(tradeNo1, data(again).get("channelTradeNo"));
        // 网关投递失败回调
        long ts = java.time.Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String failRaw = buildPayload("PAYMENT", paymentNo1, tradeNo1, "SIM_ALIPAY", "100.00", "FAILED", ts, nonce);
        assertEquals("SUCCESS", sendSigned("SIM_ALIPAY", failRaw, ts, nonce).getBody());
        assertEquals("FAILED", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo1).get("status"));
        assertEquals("PENDING_PAY", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));

        // 重新发起并成功
        String paymentNo2 = initiate(f, "SIM_WECHAT");
        ResponseEntity<Map> okTrade = post("/api/pay/sim/trades",
                Map.of("bizType", "PAYMENT", "bizNo", paymentNo2, "result", "SUCCESS"), f.user().token());
        assertEquals("SUCCESS", data(okTrade).get("status"));
        String tradeNo2 = (String) data(okTrade).get("channelTradeNo");
        assertEquals("SUCCESS", sendSuccess(paymentNo2, "SIM_WECHAT", "100.00", tradeNo2).getBody());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));
        assertEquals("FAILED", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo1).get("status"));
    }

    @Test
    void lateCallbackAfterCancelCompensatesWallet() {
        OrderFixture f = createOrder("t4", false, "100.00");
        String paymentNo = initiate(f, "SIM_ALIPAY");
        ResponseEntity<Map> cancel = post("/api/orders/" + f.orderNo() + "/cancel", null, f.user().token());
        assertEquals(200, cancel.getStatusCode().value());
        assertEquals("CLOSED", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));
        assertEquals("CANCELLED", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));

        ResponseEntity<String> late = sendSuccess(paymentNo, "SIM_ALIPAY", "100.00", "SIMLATE01");
        assertEquals(200, late.getStatusCode().value());
        assertEquals("SUCCESS", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));
        assertEquals("CANCELLED", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));
        assertEquals(0, new BigDecimal("600.00").compareTo((BigDecimal) db.row(
                "SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", f.user().userId()).get("balance")));
        Map<String, Object> refund = db.row("SELECT * FROM refund WHERE payment_id = (SELECT id FROM payment WHERE payment_no = ?)", paymentNo);
        assertNotNull(refund);
        assertEquals("CANCEL_COMPENSATE", refund.get("type"));
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) refund.get("amount")));
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) db.row("SELECT refunded_amount FROM payment WHERE payment_no = ?", paymentNo).get("refundedAmount")));
        assertTrue(db.count("SELECT count(*) FROM wallet_transaction WHERE type = 'REFUND' AND ref_id = ?", refund.get("refundNo")) == 1);
    }

    @Test
    void balancePayInsufficientAndSuccess() {
        OrderFixture f = createOrder("t5", false, "100.00");
        db.update("UPDATE wallet SET balance = 50.00 WHERE owner_type = 'USER' AND owner_id = ?", f.user().userId());
        ResponseEntity<Map> insufficient = post("/api/pay/order/" + f.orderNo(), Map.of("channel", "BALANCE"), f.user().token());
        assertEquals(409, insufficient.getStatusCode().value());
        assertEquals("BALANCE_INSUFFICIENT", errorCode(insufficient));
        assertEquals(0L, db.count("SELECT count(*) FROM payment WHERE order_id = ?", f.orderId()));
        assertEquals("PENDING_PAY", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));

        db.update("UPDATE wallet SET balance = 200.00 WHERE owner_type = 'USER' AND owner_id = ?", f.user().userId());
        ResponseEntity<Map> ok = post("/api/pay/order/" + f.orderNo(), Map.of("channel", "BALANCE"), f.user().token());
        assertEquals(200, ok.getStatusCode().value());
        assertEquals("SUCCESS", data(ok).get("status"));
        assertEquals("PAID", data(ok).get("orderStatus"));
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) db.row(
                "SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", f.user().userId()).get("balance")));
        Map<String, Object> txn = db.row("SELECT * FROM wallet_transaction WHERE wallet_id = (SELECT id FROM wallet WHERE owner_type = 'USER' AND owner_id = ?) AND type = 'PAY'", f.user().userId());
        assertNotNull(txn);
        assertEquals(0, new BigDecimal("-100.00").compareTo((BigDecimal) txn.get("amount")));
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) txn.get("balanceAfter")));
    }

    @Test
    void duplicatePaymentsSecondOneCompensated() {
        OrderFixture f = createOrder("t6", false, "100.00");
        String p1 = initiate(f, "SIM_ALIPAY");
        String p2 = initiate(f, "SIM_WECHAT");
        assertEquals("CLOSED", db.row("SELECT status FROM payment WHERE payment_no = ?", p1).get("status"));
        // 第二笔先成功 → 订单 PAID
        assertEquals("SUCCESS", sendSuccess(p2, "SIM_WECHAT", "100.00", "SIMT6002").getBody());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));
        assertEquals("SUCCESS", db.row("SELECT status FROM payment WHERE payment_no = ?", p2).get("status"));
        // 第一笔（已关闭）迟到成功 → 自动补偿退款入钱包
        assertEquals("SUCCESS", sendSuccess(p1, "SIM_ALIPAY", "100.00", "SIMT6001").getBody());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE id = ?", f.orderId()).get("status"));
        assertEquals(0, new BigDecimal("600.00").compareTo((BigDecimal) db.row(
                "SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", f.user().userId()).get("balance")));
        assertEquals(1L, db.count("SELECT count(*) FROM refund WHERE payment_id = (SELECT id FROM payment WHERE payment_no = ?) AND type = 'CANCEL_COMPENSATE'", p1));
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) db.row("SELECT refunded_amount FROM payment WHERE payment_no = ?", p1).get("refundedAmount")));
        assertEquals(1L, db.count("SELECT count(*) FROM trade_order_log WHERE order_id = ? AND to_status = 'PAID'", f.orderId()));
    }
}
