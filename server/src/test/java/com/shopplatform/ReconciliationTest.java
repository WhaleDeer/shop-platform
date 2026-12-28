package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.shopplatform.payment.SimChannelService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReconciliationTest extends BaseIntegrationTest {

    @Autowired
    private SimChannelService simChannelService;

    private String payOnline(ShopFixture shop, UserFixture user, long skuId, String suffix) {
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1)), "addressId", user.addressId(), "coupons", List.of()), user.token());
        assertEquals(200, created.getStatusCode().value());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        ResponseEntity<Map> payInit = post("/api/pay/order/" + orderNo, Map.of("channel", "SIM_ALIPAY"), user.token());
        String paymentNo = (String) data(payInit).get("paymentNo");
        ResponseEntity<Map> payTrade = post("/api/pay/sim/trades",
                Map.of("bizType", "PAYMENT", "bizNo", paymentNo, "result", "SUCCESS"), user.token());
        assertEquals(200, payTrade.getStatusCode().value());
        String tradeNo = (String) data(payTrade).get("channelTradeNo");
        long ts = Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String raw = "{\"bizType\":\"PAYMENT\",\"outTradeNo\":\"" + paymentNo + "\",\"channelTradeNo\":\"" + tradeNo
                + "\",\"channel\":\"SIM_ALIPAY\",\"amount\":\"100.00\",\"status\":\"SUCCESS\",\"timestamp\":"
                + ts + ",\"nonce\":\"" + nonce + "\"}";
        String signature = simChannelService.sign(ts, nonce, raw);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Sim-Signature", signature);
        headers.set("X-Sim-Timestamp", String.valueOf(ts));
        headers.set("X-Sim-Nonce", nonce);
        ResponseEntity<String> callback = rest.exchange("/api/pay/callback/SIM_ALIPAY", HttpMethod.POST,
                new HttpEntity<>(raw, headers), String.class);
        assertEquals("SUCCESS", callback.getBody());
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE order_no = ?", orderNo).get("status"));
        String erpToken = createErpStaff(shop.merchantId(), "rec_erp_" + suffix, "WAREHOUSE");
        assertEquals(200, shipOrder(erpToken, orderNo).getStatusCode().value());
        assertEquals(200, post("/api/orders/" + orderNo + "/confirm-receive", null, user.token()).getStatusCode().value());
        return orderNo;
    }

    @Test
    void fullFlowReconcilesMatchThenDetectsMismatch() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("对账测试店", "rec_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "对账商品", "REC-SKU1", "100.00", 10);
        UserFixture user = createUser("rec_user");

        // 订单1：完成不退款；订单2：完成后退货退款（整单售后退款）
        String orderNo1 = payOnline(shop, user, skuId, "o1");
        String orderNo2 = payOnline(shop, user, skuId, "o2");
        long orderId2 = ((Number) db.row("SELECT id FROM trade_order WHERE order_no = ?", orderNo2).get("id")).longValue();
        long itemId2 = ((Number) db.row("SELECT id FROM trade_order_item WHERE order_id = ?", orderId2).get("id")).longValue();
        ResponseEntity<Map> applied = post("/api/after-sales",
                Map.of("orderItemId", itemId2, "type", "RETURN_REFUND", "reason", "退货"), user.token());
        assertEquals(200, applied.getStatusCode().value());
        String afterSaleNo = (String) data(applied).get("afterSaleNo");
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNo + "/approve", null, shop.ownerToken()).getStatusCode().value());
        assertEquals(200, post("/api/after-sales/" + afterSaleNo + "/return-shipment",
                Map.of("company", "SF", "trackingNo", "RT-REC"), user.token()).getStatusCode().value());
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNo + "/confirm-received", null, shop.ownerToken()).getStatusCode().value());
        assertEquals("REFUNDED", db.row("SELECT status FROM after_sale WHERE after_sale_no = ?", afterSaleNo).get("status"));
        assertEquals(9, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", skuId).get("stock")).intValue());

        // 用户充值 50（模拟渠道回调）
        ResponseEntity<Map> rc = post("/api/user/wallet/recharges", Map.of("amount", "50.00", "channel", "SIM_WECHAT"), user.token());
        String rechargeNo = (String) data(rc).get("rechargeNo");
        ResponseEntity<Map> rcTrade = post("/api/pay/sim/trades",
                Map.of("bizType", "RECHARGE", "bizNo", rechargeNo, "result", "SUCCESS"), user.token());
        assertEquals(200, rcTrade.getStatusCode().value());
        String rcTradeNo = (String) data(rcTrade).get("channelTradeNo");
        long ts = Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String raw = "{\"bizType\":\"RECHARGE\",\"outTradeNo\":\"" + rechargeNo + "\",\"channelTradeNo\":\"" + rcTradeNo
                + "\",\"channel\":\"SIM_WECHAT\",\"amount\":\"50.00\",\"status\":\"SUCCESS\",\"timestamp\":"
                + ts + ",\"nonce\":\"" + nonce + "\"}";
        String sig = simChannelService.sign(ts, nonce, raw);
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set("X-Sim-Signature", sig);
        h.set("X-Sim-Timestamp", String.valueOf(ts));
        h.set("X-Sim-Nonce", nonce);
        ResponseEntity<String> rcCallback = rest.exchange("/api/pay/callback/SIM_WECHAT", HttpMethod.POST,
                new HttpEntity<>(raw, h), String.class);
        assertEquals("SUCCESS", rcCallback.getBody());
        // 500 初始 + 100 售后退款 + 50 充值
        assertEquals(0, new BigDecimal("650.00").compareTo((BigDecimal) db.row(
                "SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", user.userId()).get("balance")));

        // 未支付订单的锁定库存也应被对账计入，且不误报 STOCK MISMATCH
        ResponseEntity<Map> pending = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1)), "addressId", user.addressId(), "coupons", List.of()), user.token());
        assertEquals(200, pending.getStatusCode().value());

        // 结算（gross 200, commission 10-5=5（退款冲回佣金）, refund 100, net 95）→ 确认 → 打款；商家提现申请 10
        String admin = adminToken();
        String today = LocalDate.now().toString();
        // 结算补跑只支持已结束的自然日：今天/未来日期应被拒绝
        assertEquals(400, post("/api/admin/finance/settlements/run?date=" + today, null, admin).getStatusCode().value());
        // 将账本入账时间回拨到昨天后按昨天补跑
        db.update("UPDATE merchant_ledger SET created_at = now() - interval '1 day' WHERE merchant_id = ?", shop.merchantId());
        String yesterday = LocalDate.now().minusDays(1).toString();
        assertEquals(200, post("/api/admin/finance/settlements/run?date=" + yesterday, null, admin).getStatusCode().value());
        Map<String, Object> settlement = db.row("SELECT * FROM settlement WHERE merchant_id = ?", shop.merchantId());
        assertEquals(0, new BigDecimal("95.00").compareTo((BigDecimal) settlement.get("netAmount")));
        assertEquals(0, new BigDecimal("5.00").compareTo((BigDecimal) settlement.get("commissionAmount")));
        long settlementId = ((Number) settlement.get("id")).longValue();
        assertEquals(200, post("/api/admin/finance/settlements/" + settlementId + "/confirm", null, admin).getStatusCode().value());
        assertEquals(200, post("/api/admin/finance/settlements/" + settlementId + "/pay", null, admin).getStatusCode().value());
        ResponseEntity<Map> withdraw = post("/api/finance/withdrawals",
                Map.of("amount", "10.00", "bankName", "工商银行", "accountName", "店主", "accountNo", "6222000011113333"), shop.ownerToken());
        assertEquals(200, withdraw.getStatusCode().value());

        // 对账 → 全部 MATCH
        ResponseEntity<Map> run = post("/api/admin/finance/reconciliation/run", Map.of("date", today), admin);
        assertEquals(200, run.getStatusCode().value(), String.valueOf(run.getBody()));
        Map<String, Object> batch = data(run);
        assertEquals("MATCH", batch.get("status"));
        assertEquals(0L, ((Number) batch.get("mismatchCount")).longValue());
        List<Map<String, Object>> items = (List<Map<String, Object>>) batch.get("items");
        assertTrue(items.stream().allMatch(i -> "MATCH".equals(i.get("status"))));
        for (String type : List.of("PAYMENT_VS_CHANNEL", "RECHARGE_VS_CHANNEL", "ORDER_VS_PAYMENT", "REFUND_VS_PAYMENT", "WALLET_BALANCE", "SETTLEMENT", "STOCK")) {
            assertTrue(items.stream().anyMatch(i -> type.equals(i.get("checkType"))), "缺少对账项类型: " + type);
        }
        assertTrue(orderNo1 != null && orderNo2 != null);

        // 人为改库存 → STOCK MISMATCH
        db.update("UPDATE inventory SET stock = 1 WHERE sku_id = ?", skuId);
        ResponseEntity<Map> run2 = post("/api/admin/finance/reconciliation/run", Map.of("date", today), admin);
        Map<String, Object> batch2 = data(run2);
        assertEquals("MISMATCH", batch2.get("status"));
        List<Map<String, Object>> items2 = (List<Map<String, Object>>) batch2.get("items");
        assertTrue(items2.stream().anyMatch(i -> "STOCK".equals(i.get("checkType")) && "MISMATCH".equals(i.get("status"))));
        assertEquals(1L, ((Number) batch2.get("mismatchCount")).longValue());

        // 恢复库存，改 payment.channel_trade_no → PAYMENT_VS_CHANNEL MISMATCH
        db.update("UPDATE inventory SET stock = 9 WHERE sku_id = ?", skuId);
        db.update("UPDATE payment SET channel_trade_no = 'WRONG' WHERE order_id = ?", orderId2);
        ResponseEntity<Map> run3 = post("/api/admin/finance/reconciliation/run", Map.of("date", today), admin);
        Map<String, Object> batch3 = data(run3);
        assertEquals("MISMATCH", batch3.get("status"));
        List<Map<String, Object>> items3 = (List<Map<String, Object>>) batch3.get("items");
        assertTrue(items3.stream().anyMatch(i -> "PAYMENT_VS_CHANNEL".equals(i.get("checkType")) && "MISMATCH".equals(i.get("status"))));
        // 重跑同日期只保留一个批次
        assertEquals(1L, db.count("SELECT count(*) FROM reconciliation_batch WHERE biz_date = ?", LocalDate.now()));
    }
}
