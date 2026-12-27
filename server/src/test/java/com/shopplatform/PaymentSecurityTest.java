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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentSecurityTest extends BaseIntegrationTest {

    @Autowired
    private SimChannelService simChannelService;

    private record OrderFixture(ShopFixture shop, UserFixture user, long skuId, String orderNo) {
    }

    private OrderFixture readyOrder(String suffix) {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("支付安全店" + suffix, "psec_owner_" + suffix);
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "支付安全商品" + suffix, "PSEC-SKU-" + suffix, "100.00", 10);
        UserFixture user = createUser("psec_user_" + suffix);
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1)), "addressId", user.addressId(), "coupons", List.of()),
                user.token());
        assertEquals(200, created.getStatusCode().value());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        return new OrderFixture(shop, user, skuId, orderNo);
    }

    private String initiate(OrderFixture f, String channel) {
        ResponseEntity<Map> resp = post("/api/pay/order/" + f.orderNo(), Map.of("channel", channel), f.user().token());
        assertEquals(200, resp.getStatusCode().value(), String.valueOf(resp.getBody()));
        return (String) data(resp).get("paymentNo");
    }

    private String payload(String businessType, String outTradeNo, String tradeNo, String channel, String amount, String status, long ts, String nonce) {
        return "{\"bizType\":\"" + businessType + "\",\"outTradeNo\":\"" + outTradeNo + "\",\"channelTradeNo\":\"" + tradeNo
                + "\",\"channel\":\"" + channel + "\",\"amount\":\"" + amount + "\",\"status\":\"" + status
                + "\",\"timestamp\":" + ts + ",\"nonce\":\"" + nonce + "\"}";
    }

    private ResponseEntity<String> deliver(String channel, String raw, String signature, long ts, String nonce) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Sim-Signature", signature);
        headers.set("X-Sim-Timestamp", String.valueOf(ts));
        headers.set("X-Sim-Nonce", nonce);
        return rest.exchange("/api/pay/callback/" + channel, HttpMethod.POST, new HttpEntity<>(raw, headers), String.class);
    }

    private ResponseEntity<String> sendSuccess(String paymentNo, String tradeNo) {
        long ts = Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String raw = payload("PAYMENT", paymentNo, tradeNo, "SIM_ALIPAY", "100.00", "SUCCESS", ts, nonce);
        return deliver("SIM_ALIPAY", raw, simChannelService.sign(ts, nonce, raw), ts, nonce);
    }

    private BigDecimal userBalance(long userId) {
        return (BigDecimal) db.row("SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", userId).get("balance");
    }

    @Test
    void cannotSwitchToBalanceAfterChannelTradeAccepted() {
        OrderFixture f = readyOrder("switch");
        String p1 = initiate(f, "SIM_ALIPAY");
        ResponseEntity<Map> trade = post("/api/pay/sim/trades",
                Map.of("bizType", "PAYMENT", "bizNo", p1, "result", "SUCCESS"), f.user().token());
        assertEquals(200, trade.getStatusCode().value());
        String tradeNo = (String) data(trade).get("channelTradeNo");

        // 渠道已受理成功：禁止关闭该支付单改走余额支付
        ResponseEntity<Map> balance = post("/api/pay/order/" + f.orderNo(), Map.of("channel", "BALANCE"), f.user().token());
        assertEquals(409, balance.getStatusCode().value(), String.valueOf(balance.getBody()));
        assertEquals("PENDING", db.row("SELECT status FROM payment WHERE payment_no = ?", p1).get("status"));
        assertEquals("PENDING_PAY", db.row("SELECT status FROM trade_order WHERE order_no = ?", f.orderNo()).get("status"));
        assertEquals(0, new BigDecimal("500.00").compareTo(userBalance(f.user().userId())));

        // 迟到回调正常入账，钱包只扣一次机会也没有发生
        ResponseEntity<String> callback = sendSuccess(p1, tradeNo);
        assertEquals("SUCCESS", callback.getBody());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE order_no = ?", f.orderNo()).get("status"));
        assertEquals("SUCCESS", db.row("SELECT status FROM payment WHERE payment_no = ?", p1).get("status"));
        assertEquals(0, new BigDecimal("500.00").compareTo(userBalance(f.user().userId())));
        assertEquals(1L, db.count("SELECT count(*) FROM payment WHERE order_id = (SELECT id FROM trade_order WHERE order_no = ?) AND status = 'SUCCESS'", f.orderNo()));
        assertEquals(0L, db.count("SELECT count(*) FROM refund WHERE order_id = (SELECT id FROM trade_order WHERE order_no = ?)", f.orderNo()));
    }

    @Test
    void callbackProcessingFailureDoesNotConsumeNonce() {
        OrderFixture f = readyOrder("nonce");
        String paymentNo = initiate(f, "SIM_ALIPAY");
        long ts = Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        // 合法签名但金额非法 → 处理抛异常返回 500
        String badRaw = payload("PAYMENT", paymentNo, "SIMT-BAD", "SIM_ALIPAY", "abc", "SUCCESS", ts, nonce);
        ResponseEntity<String> failed = deliver("SIM_ALIPAY", badRaw, simChannelService.sign(ts, nonce, badRaw), ts, nonce);
        assertEquals(500, failed.getStatusCode().value());

        // 同一 nonce 修正后重试应能成功处理，而不是被当作重放丢弃
        String goodRaw = payload("PAYMENT", paymentNo, "SIMT-OK", "SIM_ALIPAY", "100.00", "SUCCESS", ts, nonce);
        ResponseEntity<String> retry = deliver("SIM_ALIPAY", goodRaw, simChannelService.sign(ts, nonce, goodRaw), ts, nonce);
        assertEquals(200, retry.getStatusCode().value());
        assertEquals("SUCCESS", retry.getBody());
        assertEquals("SUCCESS", db.row("SELECT status FROM payment WHERE payment_no = ?", paymentNo).get("status"));
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE order_no = ?", f.orderNo()).get("status"));
    }

    @Test
    void notifyRefreshResignsExpiredDelivery() {
        OrderFixture f = readyOrder("notify");
        String paymentNo = initiate(f, "SIM_ALIPAY");
        ResponseEntity<Map> trade = post("/api/pay/sim/trades",
                Map.of("bizType", "PAYMENT", "bizNo", paymentNo, "result", "SUCCESS"), f.user().token());
        String tradeNo = (String) data(trade).get("channelTradeNo");
        Map<String, Object> notify = db.row(
                "SELECT n.*, t.channel FROM sim_channel_notify n JOIN sim_channel_trade t ON t.id = n.trade_id "
                        + "WHERE t.biz_type = 'PAYMENT' AND t.out_trade_no = ?", paymentNo);
        // 模拟超过 ±300s 时间窗的旧通知
        db.update("UPDATE sim_channel_notify SET timestamp = ?, payload = ?, signature = 'old' WHERE id = ?",
                Instant.now().getEpochSecond() - 1000,
                payload("PAYMENT", paymentNo, tradeNo, "SIM_ALIPAY", "100.00", "SUCCESS",
                        Instant.now().getEpochSecond() - 1000, "oldnonce"),
                notify.get("id"));
        Map<String, Object> stale = db.row(
                "SELECT n.*, t.channel FROM sim_channel_notify n JOIN sim_channel_trade t ON t.id = n.trade_id "
                        + "WHERE t.biz_type = 'PAYMENT' AND t.out_trade_no = ?", paymentNo);

        Map<String, Object> refreshed = simChannelService.refreshNotify(stale);
        long newTs = ((Number) refreshed.get("timestamp")).longValue();
        String newNonce = String.valueOf(refreshed.get("nonce"));
        String newPayload = String.valueOf(refreshed.get("payload"));
        assertTrue(Math.abs(Instant.now().getEpochSecond() - newTs) <= 5, "重签应使用当前时间戳");
        assertEquals(simChannelService.sign(newTs, newNonce, newPayload), refreshed.get("signature"));

        ResponseEntity<String> callback = deliver("SIM_ALIPAY", newPayload, String.valueOf(refreshed.get("signature")), newTs, newNonce);
        assertEquals(200, callback.getStatusCode().value());
        assertEquals("SUCCESS", callback.getBody());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE order_no = ?", f.orderNo()).get("status"));
    }
}
