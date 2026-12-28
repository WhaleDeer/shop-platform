package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettlementWithdrawTest extends BaseIntegrationTest {

    private String createCompletedOrder(String suffix, ShopFixture shop, long skuId, UserFixture user) {
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1)), "addressId", user.addressId(), "coupons", List.of()), user.token());
        assertEquals(200, created.getStatusCode().value());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        assertEquals(200, post("/api/pay/order/" + orderNo, Map.of("channel", "BALANCE"), user.token()).getStatusCode().value());
        String erpToken = createErpStaff(shop.merchantId(), "settle_erp_" + suffix, "WAREHOUSE");
        assertEquals(200, shipOrder(erpToken, orderNo).getStatusCode().value());
        assertEquals(200, post("/api/orders/" + orderNo + "/confirm-receive", null, user.token()).getStatusCode().value());
        return orderNo;
    }

    @Test
    void settlementRunConfirmPayAndWithdrawApproveReject() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("结算测试店", "settle_owner");
        long sku1 = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "商品1", "ST-SKU1", "100.00", 10);
        long sku2 = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "商品2", "ST-SKU2", "200.00", 10);
        UserFixture user = createUser("settle_user");

        // 订单1：100 完成 → SALE_INCOME +100, COMMISSION -5
        String orderNo1 = createCompletedOrder("o1", shop, sku1, user);
        // 订单2：200 完成 → SALE_INCOME +200, COMMISSION -10；随后整单退款 → REFUND_DEDUCT -200
        String orderNo2 = createCompletedOrder("o2", shop, sku2, user);
        long orderId2 = ((Number) db.row("SELECT id FROM trade_order WHERE order_no = ?", orderNo2).get("id")).longValue();
        long itemId2 = ((Number) db.row("SELECT id FROM trade_order_item WHERE order_id = ?", orderId2).get("id")).longValue();
        ResponseEntity<Map> applied = post("/api/after-sales",
                Map.of("orderItemId", itemId2, "type", "RETURN_REFUND", "reason", "退货"), user.token());
        String afterSaleNo = (String) data(applied).get("afterSaleNo");
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNo + "/approve", null, shop.ownerToken()).getStatusCode().value());
        assertEquals(200, post("/api/after-sales/" + afterSaleNo + "/return-shipment", Map.of("company", "SF", "trackingNo", "RT1"), user.token()).getStatusCode().value());
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNo + "/confirm-received", null, shop.ownerToken()).getStatusCode().value());

        // 第二个商家：完成一单后整单退货退款 → 冲回收入与佣金，净额为 0 → 不生成结算单且 ledger 留未结算
        ShopFixture shop2 = createShop("零结算店", "settle_owner2");
        long skuB = createProductWithSku(shop2.merchantId(), shop2.warehouseId(), cat, "商品B", "ST-SKU3", "100.00", 10);
        UserFixture user2 = createUser("settle_user2");
        String orderNoB = createCompletedOrder("oB", shop2, skuB, user2);
        long orderIdB = ((Number) db.row("SELECT id FROM trade_order WHERE order_no = ?", orderNoB).get("id")).longValue();
        long itemIdB = ((Number) db.row("SELECT id FROM trade_order_item WHERE order_id = ?", orderIdB).get("id")).longValue();
        ResponseEntity<Map> appliedB = post("/api/after-sales",
                Map.of("orderItemId", itemIdB, "type", "RETURN_REFUND", "reason", "不想要"), user2.token());
        String afterSaleNoB = (String) data(appliedB).get("afterSaleNo");
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNoB + "/approve", null, shop2.ownerToken()).getStatusCode().value());
        assertEquals(200, post("/api/after-sales/" + afterSaleNoB + "/return-shipment",
                Map.of("company", "SF", "trackingNo", "RT-B"), user2.token()).getStatusCode().value());
        assertEquals(200, post("/api/merchant/after-sales/" + afterSaleNoB + "/confirm-received", null, shop2.ownerToken()).getStatusCode().value());

        String admin = adminToken();
        String yesterday = LocalDate.now().minusDays(1).toString();
        LocalDate yesterdayDate = LocalDate.now().minusDays(1);
        db.update("UPDATE merchant_ledger SET created_at = now() - interval '1 day' WHERE merchant_id IN (?, ?)",
                shop.merchantId(), shop2.merchantId());
        ResponseEntity<Map> run = post("/api/admin/finance/settlements/run?date=" + yesterday, null, admin);
        assertEquals(200, run.getStatusCode().value(), String.valueOf(run.getBody()));
        // 商家1 结算单：gross=300, commission=5（订单2 佣金已因退款冲回）, refund=200, net=95
        Map<String, Object> settlement = db.row("SELECT * FROM settlement WHERE merchant_id = ? AND period_end = ?", shop.merchantId(), yesterdayDate);
        assertNotNull(settlement);
        assertEquals(0, new BigDecimal("300.00").compareTo((BigDecimal) settlement.get("grossAmount")));
        assertEquals(0, new BigDecimal("5.00").compareTo((BigDecimal) settlement.get("commissionAmount")));
        assertEquals(0, new BigDecimal("200.00").compareTo((BigDecimal) settlement.get("refundAmount")));
        assertEquals(0, new BigDecimal("95.00").compareTo((BigDecimal) settlement.get("netAmount")));
        assertEquals("PENDING", settlement.get("status"));
        long settlementId = ((Number) settlement.get("id")).longValue();
        assertEquals(0L, db.count("SELECT count(*) FROM merchant_ledger WHERE merchant_id = ? AND settlement_id IS NULL", shop.merchantId()));
        assertEquals(6L, db.count("SELECT count(*) FROM merchant_ledger WHERE merchant_id = ? AND settlement_id = ?", shop.merchantId(), settlementId));
        // 同日期重复执行结算不会重复生成结算单
        assertEquals(200, post("/api/admin/finance/settlements/run?date=" + yesterday, null, admin).getStatusCode().value());
        assertEquals(1L, db.count("SELECT count(*) FROM settlement WHERE merchant_id = ? AND period_end = ?", shop.merchantId(), yesterdayDate));
        // 商家2 net=0：不生成结算单，账本留未结算
        assertEquals(0L, db.count("SELECT count(*) FROM settlement WHERE merchant_id = ?", shop2.merchantId()));
        assertEquals(4L, db.count("SELECT count(*) FROM merchant_ledger WHERE merchant_id = ? AND settlement_id IS NULL", shop2.merchantId()));

        // confirm → pay
        assertEquals(200, post("/api/admin/finance/settlements/" + settlementId + "/confirm", null, admin).getStatusCode().value());
        ResponseEntity<Map> paid = post("/api/admin/finance/settlements/" + settlementId + "/pay", null, admin);
        assertEquals(200, paid.getStatusCode().value());
        assertEquals("PAID", data(paid).get("status"));
        Map<String, Object> wallet = db.row("SELECT * FROM wallet WHERE owner_type = 'MERCHANT' AND owner_id = ?", shop.merchantId());
        assertEquals(0, new BigDecimal("95.00").compareTo((BigDecimal) wallet.get("balance")));
        assertEquals(1L, db.count("SELECT count(*) FROM wallet_transaction WHERE wallet_id = ? AND type = 'INCOME' AND amount = 95.00", wallet.get("id")));
        // 商家财务页可见
        ResponseEntity<Map> merchantSettlements = get("/api/finance/settlements", shop.ownerToken());
        assertEquals(200, merchantSettlements.getStatusCode().value());
        assertEquals(1L, ((Number) data(merchantSettlements).get("total")).longValue());

        // 提现：超额 → 409
        ResponseEntity<Map> tooMuch = post("/api/finance/withdrawals",
                Map.of("amount", "100.00", "bankName", "招商银行", "accountName", "店主", "accountNo", "6225000011112222"), shop.ownerToken());
        assertEquals(409, tooMuch.getStatusCode().value());
        assertEquals("WITHDRAW_BALANCE_INSUFFICIENT", errorCode(tooMuch));

        // 申请提现 10 → 冻结
        ResponseEntity<Map> appliedWithdraw = post("/api/finance/withdrawals",
                Map.of("amount", "10.00", "bankName", "招商银行", "accountName", "店主", "accountNo", "6225000011112222"), shop.ownerToken());
        assertEquals(200, appliedWithdraw.getStatusCode().value());
        long withdrawId = ((Number) data(appliedWithdraw).get("id")).longValue();
        assertEquals("APPLYING", data(appliedWithdraw).get("status"));
        Map<String, Object> w1 = db.row("SELECT * FROM wallet WHERE owner_type = 'MERCHANT' AND owner_id = ?", shop.merchantId());
        assertEquals(0, new BigDecimal("85.00").compareTo((BigDecimal) w1.get("balance")));
        assertEquals(0, new BigDecimal("10.00").compareTo((BigDecimal) w1.get("frozen")));
        assertEquals(1L, db.count("SELECT count(*) FROM wallet_transaction WHERE wallet_id = ? AND type = 'WITHDRAW_FREEZE' AND amount = -10.00", w1.get("id")));

        // 管理员列表掩码
        ResponseEntity<Map> adminList = get("/api/admin/finance/withdrawals", admin);
        assertEquals(200, adminList.getStatusCode().value());
        String masked = String.valueOf(((List<Map<String, Object>>) data(adminList).get("list")).get(0).get("accountNo"));
        assertEquals("************2222", masked);

        // 通过 → PAID，frozen 0
        ResponseEntity<Map> approvedWithdraw = post("/api/admin/finance/withdrawals/" + withdrawId + "/approve", null, admin);
        assertEquals(200, approvedWithdraw.getStatusCode().value());
        assertEquals("PAID", data(approvedWithdraw).get("status"));
        assertEquals("************2222", data(approvedWithdraw).get("accountNo"));
        Map<String, Object> w2 = db.row("SELECT * FROM wallet WHERE owner_type = 'MERCHANT' AND owner_id = ?", shop.merchantId());
        assertEquals(0, BigDecimal.ZERO.compareTo((BigDecimal) w2.get("frozen")));
        assertEquals(0, new BigDecimal("85.00").compareTo((BigDecimal) w2.get("balance")));

        // 再申请 5 → 拒绝 → 余额退回 + WITHDRAW_REJECT
        ResponseEntity<Map> applied2 = post("/api/finance/withdrawals",
                Map.of("amount", "5.00", "bankName", "招商银行", "accountName", "店主", "accountNo", "6225000011112222"), shop.ownerToken());
        long withdrawId2 = ((Number) data(applied2).get("id")).longValue();
        ResponseEntity<Map> rejected = post("/api/admin/finance/withdrawals/" + withdrawId2 + "/reject", Map.of("reason", "账户信息有误"), admin);
        assertEquals(200, rejected.getStatusCode().value());
        assertEquals("REJECTED", data(rejected).get("status"));
        assertEquals("************2222", data(rejected).get("accountNo"));
        Map<String, Object> w3 = db.row("SELECT * FROM wallet WHERE owner_type = 'MERCHANT' AND owner_id = ?", shop.merchantId());
        assertEquals(0, new BigDecimal("85.00").compareTo((BigDecimal) w3.get("balance")));
        assertEquals(0, BigDecimal.ZERO.compareTo((BigDecimal) w3.get("frozen")));
        assertEquals(1L, db.count("SELECT count(*) FROM wallet_transaction WHERE wallet_id = ? AND type = 'WITHDRAW_REJECT' AND amount = 5.00", w3.get("id")));
        assertTrue(db.count("SELECT count(*) FROM audit_log WHERE module = 'withdrawal'") >= 3);
        Map<String, Object> auditWithdraw = db.row("SELECT detail::text AS d FROM audit_log WHERE module = 'withdrawal' AND action = 'apply' ORDER BY id DESC LIMIT 1");
        assertTrue(!String.valueOf(auditWithdraw.get("d")).contains("6225000011112222"), "审计日志不应出现完整银行卡号");
    }
}
