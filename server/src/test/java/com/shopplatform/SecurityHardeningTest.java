package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SecurityHardeningTest extends BaseIntegrationTest {

    private record ProductFixture(long spuId, long skuId) {
    }

    private ProductFixture onSaleProduct(ShopFixture shop, long cat, String suffix, String price, int stock) {
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "安全商品" + suffix, "SEC-SKU-" + suffix, price, stock);
        long spuId = ((Number) db.row("SELECT spu_id FROM sku WHERE id = ?", skuId).get("spuId")).longValue();
        return new ProductFixture(spuId, skuId);
    }

    private Map<String, Object> couponBody(String name) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("type", "FIXED");
        m.put("thresholdAmount", 10);
        m.put("discountAmount", 5);
        m.put("totalCount", 1);
        m.put("perUserLimit", 1);
        m.put("startTime", OffsetDateTime.now().minusHours(1).toString());
        m.put("endTime", OffsetDateTime.now().plusDays(1).toString());
        return m;
    }

    @Test
    void negativePriceAndNestedValidationRejected() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("安全测试店", "sec_owner");
        ProductFixture p = onSaleProduct(shop, cat, "neg", "100.00", 10);
        UserFixture user = createUser("sec_user");

        Map<String, Object> body = new HashMap<>();
        body.put("categoryId", cat);
        body.put("name", "安全商品neg");
        body.put("skus", List.of(Map.of("id", p.skuId(), "skuCode", "SEC-SKU-neg", "name", "默认规格",
                "specs", Map.of(), "price", "-100")));
        ResponseEntity<Map> update = put("/api/merchant/products/" + p.spuId(), body, shop.ownerToken());
        assertEquals(400, update.getStatusCode().value(), String.valueOf(update.getBody()));
        assertEquals(0, new BigDecimal("100.00").compareTo(
                (BigDecimal) db.row("SELECT price FROM sku WHERE id = ?", p.skuId()).get("price")));

        ResponseEntity<Map> negQty = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", p.skuId(), "quantity", -2)), "addressId", user.addressId(), "coupons", List.of()),
                user.token());
        assertEquals(400, negQty.getStatusCode().value());

        db.update("UPDATE sku SET price = -100 WHERE id = ?", p.skuId());
        ResponseEntity<Map> negOrder = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", p.skuId(), "quantity", 1)), "addressId", user.addressId(), "coupons", List.of()),
                user.token());
        assertEquals(400, negOrder.getStatusCode().value());
        assertEquals(0, new BigDecimal("500.00").compareTo((BigDecimal) db.row(
                "SELECT balance FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", user.userId()).get("balance")));

        String admin = adminToken();
        ResponseEntity<Map> cfg = put("/api/admin/configs", Map.of("items", List.of(Map.of("key", "site_name"))), admin);
        assertEquals(400, cfg.getStatusCode().value(), String.valueOf(cfg.getBody()));
    }

    @Test
    void unapprovedMerchantCannotAccessBackend() {
        createAccountFast("apply_user");
        String token = login("apply_user", "User@123456");
        Map<String, Object> applyBody = Map.of("shopName", "待审店铺", "contactName", "张三", "contactPhone", "13800001111");
        ResponseEntity<Map> apply = post("/api/user/merchant-applies", applyBody, token);
        assertEquals(200, apply.getStatusCode().value(), String.valueOf(apply.getBody()));
        long merchantId = ((Number) data(apply).get("id")).longValue();

        assertNull(data(get("/api/auth/me", token)).get("staff"));
        ResponseEntity<Map> pendingProfile = get("/api/merchant/profile", token);
        assertEquals(409, pendingProfile.getStatusCode().value());
        assertEquals("MERCHANT_STATUS_INVALID", errorCode(pendingProfile));
        assertEquals(409, get("/api/merchant/dashboard", token).getStatusCode().value());
        assertEquals(409, get("/api/finance/settlements", token).getStatusCode().value());
        assertEquals(409, post("/api/merchant/coupons", couponBody("待审券"), token).getStatusCode().value());

        String admin = adminToken();
        assertEquals(200, post("/api/admin/merchants/" + merchantId + "/review",
                Map.of("approve", false, "rejectReason", "资料不全"), admin).getStatusCode().value());
        assertEquals(409, get("/api/merchant/profile", token).getStatusCode().value());
        assertEquals(200, post("/api/user/merchant-applies/retry", null, token).getStatusCode().value());
        assertEquals(200, post("/api/admin/merchants/" + merchantId + "/review",
                Map.of("approve", true), admin).getStatusCode().value());
        assertEquals(1L, db.count("SELECT count(*) FROM warehouse WHERE merchant_id = ? AND is_default = true", merchantId));
        assertNotNull(data(get("/api/auth/me", token)).get("staff"));
        assertEquals(200, get("/api/merchant/profile", token).getStatusCode().value());
        assertEquals(200, put("/api/merchant/profile", Map.of("shopName", "待审店铺改"), token).getStatusCode().value());

        assertEquals(200, post("/api/admin/merchants/" + merchantId + "/freeze", null, admin).getStatusCode().value());
        assertEquals(409, put("/api/merchant/profile", Map.of("shopName", "再改"), token).getStatusCode().value());
        assertEquals(409, post("/api/merchant/coupons", couponBody("冻结券"), token).getStatusCode().value());
        assertEquals(200, get("/api/merchant/orders", token).getStatusCode().value());
    }

    @Test
    void publishRequiresStockAndLastSkuIsProtected() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("上架测试店", "pub_owner");

        Map<String, Object> req = new HashMap<>();
        req.put("categoryId", cat);
        req.put("name", "零库存上架测试");
        req.put("skus", List.of(Map.of("skuCode", "PUB-1", "name", "标准", "specs", Map.of(), "price", "50.00")));
        ResponseEntity<Map> created = post("/api/merchant/products", req, shop.ownerToken());
        assertEquals(200, created.getStatusCode().value(), String.valueOf(created.getBody()));
        long spuId = ((Number) data(created).get("id")).longValue();
        long skuId = db.count("SELECT id FROM sku WHERE spu_id = ?", spuId);

        ResponseEntity<Map> noStock = post("/api/merchant/products/" + spuId + "/publish", null, shop.ownerToken());
        assertEquals(400, noStock.getStatusCode().value());
        assertEquals("DRAFT", db.row("SELECT status FROM spu WHERE id = ?", spuId).get("status"));

        db.insert("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock) VALUES (?, ?, ?, 10, 0)",
                shop.warehouseId(), shop.merchantId(), skuId);
        db.insert("INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, ref_type) "
                + "VALUES (?, ?, ?, ?, 'OTHER_IN', 10, 0, 10, 'ADJUST')", "SM-PUB-" + skuId, shop.merchantId(), shop.warehouseId(), skuId);
        assertEquals(200, post("/api/merchant/products/" + spuId + "/publish", null, shop.ownerToken()).getStatusCode().value());

        ResponseEntity<Map> disable = put("/api/merchant/skus/" + skuId + "/status", Map.of("status", "DISABLE"), shop.ownerToken());
        assertEquals(409, disable.getStatusCode().value());
        assertEquals("ENABLE", db.row("SELECT status FROM sku WHERE id = ?", skuId).get("status"));
        assertEquals(200, post("/api/merchant/products/" + spuId + "/off-sale", null, shop.ownerToken()).getStatusCode().value());
        assertEquals(200, put("/api/merchant/skus/" + skuId + "/status", Map.of("status", "DISABLE"), shop.ownerToken()).getStatusCode().value());

        // 可见性兜底：即使 SPU 被直接置为 ON_SALE，没有启用 SKU 的商品也不出现在商城列表
        db.update("UPDATE spu SET status = 'ON_SALE' WHERE id = ?", spuId);
        ResponseEntity<Map> catalog = get("/api/catalog/spus?pageSize=100", null);
        assertEquals(200, catalog.getStatusCode().value());
        List<Map<String, Object>> visible = (List<Map<String, Object>>) data(catalog).get("list");
        assertEquals(0L, visible.stream().filter(x -> ((Number) x.get("id")).longValue() == spuId).count());
        db.update("UPDATE spu SET status = 'OFF_SALE' WHERE id = ?", spuId);

        Map<String, Object> dup = new HashMap<>();
        dup.put("categoryId", cat);
        dup.put("name", "回滚测试商品");
        dup.put("skus", List.of(
                Map.of("skuCode", "ROLLBACK-OK-1", "name", "A", "specs", Map.of(), "price", "50.00"),
                Map.of("skuCode", "PUB-1", "name", "B", "specs", Map.of(), "price", "50.00")));
        ResponseEntity<Map> dupResp = post("/api/merchant/products", dup, shop.ownerToken());
        assertEquals(409, dupResp.getStatusCode().value());
        assertEquals(0L, db.count("SELECT count(*) FROM spu WHERE name = '回滚测试商品'"));
    }

    @Test
    void databaseSessionTimezoneIsShanghai() {
        List<Map<String, Object>> rows = db.rows("SHOW TimeZone");
        assertEquals(1, rows.size());
        assertEquals("Asia/Shanghai", String.valueOf(rows.get(0).values().iterator().next()));
    }

    @Test
    void longAuditPayloadKeepsValidRecord() {
        ShopFixture shop = createShop("长审计店", "audit_owner");
        String longDesc = "长".repeat(5000);
        ResponseEntity<Map> saved = put("/api/merchant/profile", Map.of("description", longDesc), shop.ownerToken());
        assertEquals(200, saved.getStatusCode().value());
        Map<String, Object> audit = db.row(
                "SELECT detail FROM audit_log WHERE module = 'merchant' AND action = 'update-profile' ORDER BY id DESC LIMIT 1");
        assertNotNull(audit, "超长参数也应保留审计记录");
        Map<?, ?> detail = (Map<?, ?>) audit.get("detail");
        assertEquals(Boolean.TRUE, detail.get("truncated"));
    }
}
