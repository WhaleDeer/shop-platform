package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class OrderFlowTest extends BaseIntegrationTest {

    @Test
    void splitOrderDiscountAllocationShipCompleteReview() {
        long cat = createCategoryL2();
        ShopFixture shop1 = createShop("店A", "flow_a");
        ShopFixture shop2 = createShop("店B", "flow_b");
        long skuA1 = createProductWithSku(shop1.merchantId(), shop1.warehouseId(), cat, "商品A1", "FLOW-A1", "100.00", 10);
        long skuA2 = createProductWithSku(shop1.merchantId(), shop1.warehouseId(), cat, "商品A2", "FLOW-A2", "50.00", 10);
        long skuB1 = createProductWithSku(shop2.merchantId(), shop2.warehouseId(), cat, "商品B1", "FLOW-B1", "50.00", 10);
        db.insert("INSERT INTO promotion (merchant_id, name, threshold_amount, reduce_amount, start_time, end_time, status) "
                + "VALUES (?, '满100减10', 100.00, 10.00, now() - interval '1 hour', now() + interval '1 day', 'ACTIVE')", shop1.merchantId());
        long couponId = db.insert(
                "INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, '满50减5', 'FIXED', 50.00, 5.00, 10, 1, now() - interval '1 hour', now() + interval '1 day', 'ACTIVE')",
                shop1.merchantId());
        UserFixture u = createUser("flow_user");
        ResponseEntity<Map> claim = post("/api/user/coupons/" + couponId + "/claim", null, u.token());
        long userCouponId = ((Number) data(claim).get("id")).longValue();

        Map<String, Object> body = Map.of(
                "items", List.of(
                        Map.of("skuId", skuA1, "quantity", 1),
                        Map.of("skuId", skuA2, "quantity", 1),
                        Map.of("skuId", skuB1, "quantity", 1)),
                "addressId", u.addressId(),
                "coupons", List.of(Map.of("merchantId", shop1.merchantId(), "userCouponId", userCouponId)));
        ResponseEntity<Map> created = post("/api/orders", body, u.token());
        assertEquals(200, created.getStatusCode().value());
        List<String> orderNos = (List<String>) data(created).get("orderNos");
        assertEquals(2, orderNos.size());

        String orderNo1 = null;
        String orderNo2 = null;
        for (String no : orderNos) {
            Map<String, Object> d = data(get("/api/orders/" + no, u.token()));
            if (((Number) d.get("merchantId")).longValue() == shop1.merchantId()) {
                orderNo1 = no;
            } else {
                orderNo2 = no;
            }
        }
        assertNotNull(orderNo1);
        assertNotNull(orderNo2);

        Map<String, Object> o1 = data(get("/api/orders/" + orderNo1, u.token()));
        assertEquals("150.00", o1.get("itemAmount"));
        assertEquals("10.00", o1.get("promotionReduce"));
        assertEquals("5.00", o1.get("couponDiscount"));
        assertEquals("15.00", o1.get("discountAmount"));
        assertEquals("135.00", o1.get("payAmount"));
        List<Map<String, Object>> items1 = (List<Map<String, Object>>) o1.get("items");
        assertEquals(2, items1.size());
        assertEquals("10.00", items1.get(0).get("discountAmount"));
        assertEquals("90.00", items1.get(0).get("payAmount"));
        assertEquals("5.00", items1.get(1).get("discountAmount"));
        assertEquals("45.00", items1.get(1).get("payAmount"));
        BigDecimal sumPay = BigDecimal.ZERO;
        for (Map<String, Object> it : items1) {
            sumPay = sumPay.add(new BigDecimal(String.valueOf(it.get("payAmount"))));
        }
        assertEquals(new BigDecimal("135.00"), sumPay);

        Map<String, Object> o2 = data(get("/api/orders/" + orderNo2, u.token()));
        assertEquals("50.00", o2.get("itemAmount"));
        assertEquals("0.00", o2.get("discountAmount"));
        assertEquals("50.00", o2.get("payAmount"));

        assertEquals("LOCKED", db.row("SELECT status FROM user_coupon WHERE id = ?", userCouponId).get("status"));
        assertEquals(1, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuA1).get("lockedStock")).intValue());
        assertEquals(1, ((Number) db.row("SELECT locked_stock FROM inventory WHERE sku_id = ?", skuB1).get("lockedStock")).intValue());

        // 发货（ERP 仓管）→ 库存 stock−q、locked−q、SALE_OUT 一条；随后确认收货 → COMPLETED + 商家账本
        long orderId1 = ((Number) o1.get("id")).longValue();
        ResponseEntity<Map> paid = post("/api/pay/order/" + orderNo1, Map.of("channel", "BALANCE"), u.token());
        assertEquals(200, paid.getStatusCode().value(), String.valueOf(paid.getBody()));
        assertEquals("PAID", db.row("SELECT status FROM trade_order WHERE id = ?", orderId1).get("status"));
        String erpToken = createErpStaff(shop1.merchantId(), "flow_erp", "WAREHOUSE");
        ResponseEntity<Map> shipped = shipOrder(erpToken, orderNo1);
        assertEquals(200, shipped.getStatusCode().value(), String.valueOf(shipped.getBody()));
        assertEquals("SHIPPED", db.row("SELECT status FROM trade_order WHERE id = ?", orderId1).get("status"));
        Map<String, Object> invA1 = db.row("SELECT stock, locked_stock FROM inventory WHERE sku_id = ?", skuA1);
        assertEquals(9, ((Number) invA1.get("stock")).intValue());
        assertEquals(0, ((Number) invA1.get("lockedStock")).intValue());
        assertEquals(1L, db.count("SELECT count(*) FROM stock_movement WHERE sku_id = ? AND type = 'SALE_OUT' AND ref_id = ?", skuA1, orderNo1));
        ResponseEntity<Map> confirm = post("/api/orders/" + orderNo1 + "/confirm-receive", null, u.token());
        assertEquals(200, confirm.getStatusCode().value());
        assertEquals("COMPLETED", db.row("SELECT status FROM trade_order WHERE id = ?", orderId1).get("status"));
        Map<String, Object> ledger = db.row(
                "SELECT coalesce(sum(CASE WHEN type = 'SALE_INCOME' THEN amount ELSE 0 END), 0) AS income, "
                        + "coalesce(sum(CASE WHEN type = 'COMMISSION' THEN amount ELSE 0 END), 0) AS commission "
                        + "FROM merchant_ledger WHERE order_id = ?", orderId1);
        assertEquals(0, new BigDecimal("135.00").compareTo((BigDecimal) ledger.get("income")));
        assertEquals(0, new BigDecimal("-6.75").compareTo((BigDecimal) ledger.get("commission")));
        assertEquals(4L, db.count("SELECT count(*) FROM merchant_ledger WHERE order_id = ?", orderId1));

        // 评价：唯一约束
        Map<String, Object> completed = data(get("/api/orders/" + orderNo1, u.token()));
        List<Map<String, Object>> completedItems = (List<Map<String, Object>>) completed.get("items");
        long itemId = ((Number) completedItems.get(0).get("id")).longValue();
        long spuId = ((Number) completedItems.get(0).get("spuId")).longValue();
        ResponseEntity<Map> review = post("/api/orders/" + orderNo1 + "/items/" + itemId + "/review",
                Map.of("rating", 5, "content", "质量很好"), u.token());
        assertEquals(200, review.getStatusCode().value());
        long reviewId = ((Number) data(review).get("id")).longValue();
        ResponseEntity<Map> secondReview = post("/api/orders/" + orderNo1 + "/items/" + itemId + "/review",
                Map.of("rating", 4, "content", "重复评价"), u.token());
        assertEquals(409, secondReview.getStatusCode().value());
        ResponseEntity<Map> reviews = get("/api/catalog/spus/" + spuId + "/reviews", null);
        assertEquals(200, reviews.getStatusCode().value());
        assertEquals(1L, ((Number) data(reviews).get("total")).longValue());
        ResponseEntity<Map> reply = post("/api/merchant/reviews/" + reviewId + "/reply",
                Map.of("content", "感谢支持"), shop1.ownerToken());
        assertEquals(200, reply.getStatusCode().value());
        assertEquals("感谢支持", data(reply).get("replyContent"));
        ResponseEntity<Map> otherShopReply = post("/api/merchant/reviews/" + reviewId + "/reply",
                Map.of("content", "越权回复"), shop2.ownerToken());
        assertEquals(404, otherShopReply.getStatusCode().value());
    }
}
