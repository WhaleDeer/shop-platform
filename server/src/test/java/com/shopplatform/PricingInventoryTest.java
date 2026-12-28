package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PricingInventoryTest extends BaseIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Test
    void promotionValidationAndPreviewMatchOrder() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("定价测试店", "price_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "五毛商品", "PRICE-SKU1", "0.50", 5);
        UserFixture user = createUser("price_user");

        // 满减金额必须小于门槛金额
        Map<String, Object> badPromo = new LinkedHashMap<>();
        badPromo.put("name", "满10减10");
        badPromo.put("thresholdAmount", 10);
        badPromo.put("reduceAmount", 10);
        badPromo.put("startTime", java.time.OffsetDateTime.now().minusHours(1).toString());
        badPromo.put("endTime", java.time.OffsetDateTime.now().plusDays(1).toString());
        ResponseEntity<Map> bad = post("/api/merchant/promotions", badPromo, shop.ownerToken());
        assertEquals(400, bad.getStatusCode().value(), String.valueOf(bad.getBody()));

        // 无门槛满减大于商品金额：预览与下单都按 0.01 保底，结果一致
        db.insert("INSERT INTO promotion (merchant_id, name, threshold_amount, reduce_amount, start_time, end_time, status) "
                + "VALUES (?, '无门槛减1', 0, 1.00, now() - interval '1 hour', now() + interval '1 day', 'ACTIVE')", shop.merchantId());
        ResponseEntity<Map> preview = post("/api/orders/preview",
                Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1))), user.token());
        assertEquals(200, preview.getStatusCode().value());
        Map<String, Object> group = ((List<Map<String, Object>>) data(preview).get("groups")).get(0);
        assertEquals(0, new BigDecimal("0.49").compareTo(new BigDecimal(String.valueOf(group.get("promotionReduce")))));
        assertEquals(0, new BigDecimal("0.01").compareTo(new BigDecimal(String.valueOf(group.get("payable")))));

        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", skuId, "quantity", 1)), "addressId", user.addressId(), "coupons", List.of()),
                user.token());
        assertEquals(200, created.getStatusCode().value(), String.valueOf(created.getBody()));
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE order_no = ?", orderNo);
        assertEquals(0, new BigDecimal("0.01").compareTo((BigDecimal) order.get("payAmount")));
        assertEquals(0, new BigDecimal("0.49").compareTo((BigDecimal) order.get("promotionReduce")));
        assertEquals(0, new BigDecimal("0.00").compareTo((BigDecimal) order.get("couponDiscount")));
        assertEquals(0, new BigDecimal("0.49").compareTo((BigDecimal) order.get("discountAmount")));
    }

    @Test
    void discountAllocationUsesLargestRemainder() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("分摊测试店", "alloc_owner");
        List<Long> skuIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            skuIds.add(createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "一分商品" + i, "ALLOC-SKU-" + i, "0.01", 5));
        }
        UserFixture user = createUser("alloc_user");
        long couponId = db.insert(
                "INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, total_count, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, '无门槛3分', 'FIXED', 0, 0.03, 10, 1, now() - interval '1 hour', now() + interval '1 day', 'ACTIVE')",
                shop.merchantId());
        ResponseEntity<Map> claim = post("/api/user/coupons/" + couponId + "/claim", null, user.token());
        assertEquals(200, claim.getStatusCode().value());
        long userCouponId = ((Number) data(claim).get("id")).longValue();

        List<Map<String, Object>> items = skuIds.stream().map(id -> Map.<String, Object>of("skuId", id, "quantity", 1)).toList();
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", items, "addressId", user.addressId(),
                        "coupons", List.of(Map.of("merchantId", shop.merchantId(), "userCouponId", userCouponId))),
                user.token());
        assertEquals(200, created.getStatusCode().value(), String.valueOf(created.getBody()));
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE order_no = ?", orderNo);
        assertEquals(0, new BigDecimal("0.02").compareTo((BigDecimal) order.get("payAmount")));
        assertEquals(0, new BigDecimal("0.03").compareTo((BigDecimal) order.get("couponDiscount")));
        List<Map<String, Object>> orderItems = db.rows(
                "SELECT * FROM trade_order_item WHERE order_id = ? ORDER BY id", order.get("id"));
        BigDecimal discountSum = BigDecimal.ZERO;
        BigDecimal paySum = BigDecimal.ZERO;
        for (Map<String, Object> item : orderItems) {
            BigDecimal itemAmount = (BigDecimal) item.get("itemAmount");
            BigDecimal discount = (BigDecimal) item.get("discountAmount");
            BigDecimal pay = (BigDecimal) item.get("payAmount");
            assertTrue(discount.compareTo(BigDecimal.ZERO) >= 0, "折扣分摊不能为负: " + discount);
            assertTrue(pay.compareTo(BigDecimal.ZERO) >= 0, "实付不能为负: " + pay);
            assertTrue(pay.compareTo(itemAmount) <= 0, "实付不能高于商品小计");
            assertEquals(0, itemAmount.compareTo(discount.add(pay)));
            discountSum = discountSum.add(discount);
            paySum = paySum.add(pay);
        }
        assertEquals(0, new BigDecimal("0.03").compareTo(discountSum));
        assertEquals(0, new BigDecimal("0.02").compareTo(paySum));
    }

    @Test
    void stocktakeUsesLiveStockAndDedupesSkus() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("盘点测试店", "st_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "盘点商品", "STK-SKU1", "100.00", 100);
        String erp = createErpStaff(shop.merchantId(), "st_erp", "WAREHOUSE");

        ResponseEntity<Map> created = post("/api/erp/stocktakes",
                Map.of("warehouseId", shop.warehouseId(), "skuIds", List.of(skuId, skuId), "remark", "双重复 SKU"), erp);
        assertEquals(200, created.getStatusCode().value(), String.valueOf(created.getBody()));
        long stocktakeId = ((Number) data(created).get("id")).longValue();
        List<Map<String, Object>> items = (List<Map<String, Object>>) data(created).get("items");
        assertEquals(1, items.size(), "重复 SKU 应去重为一条盘点明细");

        // 盘点期间入库 10 件 → 在库 110
        ResponseEntity<Map> adjust = post("/api/erp/inventory/adjust",
                Map.of("warehouseId", shop.warehouseId(), "skuId", skuId, "type", "OTHER_IN", "quantity", 10, "remark", "盘点期间入库"), erp);
        assertEquals(200, adjust.getStatusCode().value(), String.valueOf(adjust.getBody()));

        long itemId = ((Number) items.get(0).get("id")).longValue();
        assertEquals(200, put("/api/erp/stocktakes/" + stocktakeId,
                Map.of("items", List.of(Map.of("id", itemId, "actualStock", 105))), erp).getStatusCode().value());
        ResponseEntity<Map> done = post("/api/erp/stocktakes/" + stocktakeId + "/complete", null, erp);
        assertEquals(200, done.getStatusCode().value(), String.valueOf(done.getBody()));

        assertEquals(105, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", skuId).get("stock")).intValue());
        assertEquals(105L, db.count("SELECT COALESCE(sum(quantity), 0) FROM stock_movement WHERE sku_id = ?", skuId));
        // 差异以完成时实时库存为基准（105 - 110 = -5），与生成的盘盈/盘亏流水数量一致
        assertEquals(-5, ((Number) db.row("SELECT diff FROM stocktake_item WHERE id = ?", itemId).get("diff")).intValue());

        String admin = adminToken();
        ResponseEntity<Map> rec = post("/api/admin/finance/reconciliation/run",
                Map.of("date", LocalDate.now(ZONE).toString()), admin);
        assertEquals(200, rec.getStatusCode().value());
        assertEquals("MATCH", data(rec).get("status"), String.valueOf(data(rec)));
    }

    @Test
    void addingSkuCreatesDefaultWarehouseInventoryRow() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("SKU入库测试店", "sku_inv_owner");
        String warehouse = createErpStaff(shop.merchantId(), "sku_inv_wh", "WAREHOUSE");

        Map<String, Object> sku1 = new LinkedHashMap<>();
        sku1.put("skuCode", "SKU-INV-1");
        sku1.put("name", "默认规格");
        sku1.put("specs", Map.of("颜色", "黑"));
        sku1.put("price", "10.00");
        sku1.put("warnStock", 0);
        sku1.put("status", "ENABLE");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("categoryId", cat);
        body.put("name", "SKU 入库测试商品");
        body.put("subtitle", "");
        body.put("description", "");
        body.put("images", List.of());
        body.put("attrs", Map.of());
        body.put("specDef", List.of());
        body.put("skus", List.of(sku1));

        ResponseEntity<Map> created = post("/api/merchant/products", body, shop.ownerToken());
        assertEquals(200, created.getStatusCode().value(), String.valueOf(created.getBody()));
        long spuId = ((Number) data(created).get("id")).longValue();
        long firstSkuId = ((Number) db.row("SELECT id FROM sku WHERE sku_code = 'SKU-INV-1'").get("id")).longValue();
        assertNotNull(db.row("SELECT id FROM inventory WHERE warehouse_id = ? AND sku_id = ?", shop.warehouseId(), firstSkuId));

        // 已有商品追加一个无 id 的新 SKU，应自动生成默认仓 0 库存行
        Map<String, Object> existing = new LinkedHashMap<>(sku1);
        existing.put("id", firstSkuId);
        Map<String, Object> sku2 = new LinkedHashMap<>();
        sku2.put("skuCode", "SKU-INV-2");
        sku2.put("name", "新增规格");
        sku2.put("specs", Map.of("颜色", "白"));
        sku2.put("price", "12.00");
        sku2.put("warnStock", 0);
        sku2.put("status", "ENABLE");
        body.put("skus", List.of(existing, sku2));
        ResponseEntity<Map> updated = put("/api/merchant/products/" + spuId, body, shop.ownerToken());
        assertEquals(200, updated.getStatusCode().value(), String.valueOf(updated.getBody()));

        Map<String, Object> secondSku = db.row("SELECT id FROM sku WHERE sku_code = 'SKU-INV-2'");
        assertNotNull(secondSku);
        long secondSkuId = ((Number) secondSku.get("id")).longValue();
        Map<String, Object> inv = db.row("SELECT stock, locked_stock FROM inventory WHERE warehouse_id = ? AND sku_id = ?",
                shop.warehouseId(), secondSkuId);
        assertNotNull(inv, "新 SKU 应自动在默认仓生成库存记录");
        assertEquals(0, ((Number) inv.get("stock")).intValue());

        ResponseEntity<Map> adjust = post("/api/erp/inventory/adjust",
                Map.of("warehouseId", shop.warehouseId(), "skuId", secondSkuId, "type", "OTHER_IN", "quantity", 5, "remark", "首次入库"), warehouse);
        assertEquals(200, adjust.getStatusCode().value(), String.valueOf(adjust.getBody()));
        assertEquals(5, ((Number) db.row("SELECT stock FROM inventory WHERE warehouse_id = ? AND sku_id = ?",
                shop.warehouseId(), secondSkuId).get("stock")).intValue());
    }

    @Test
    void purchaseOrderReceiveFlowCompletes() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("采购测试店", "po_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "采购商品", "PO-SKU1", "100.00", 0);
        String buyer = createErpStaff(shop.merchantId(), "po_buyer", "PURCHASER");
        String finance = createErpStaff(shop.merchantId(), "po_finance", "FINANCE");
        String warehouse = createErpStaff(shop.merchantId(), "po_warehouse", "WAREHOUSE");

        ResponseEntity<Map> supplier = post("/api/erp/suppliers", Map.of("name", "采购供应商"), buyer);
        assertEquals(200, supplier.getStatusCode().value(), String.valueOf(supplier.getBody()));
        long supplierId = ((Number) data(supplier).get("id")).longValue();

        ResponseEntity<Map> po = post("/api/erp/purchase-orders",
                Map.of("supplierId", supplierId, "warehouseId", shop.warehouseId(), "remark", "采购测试",
                        "items", List.of(Map.of("skuId", skuId, "quantity", 10, "unitCost", "5.00"))), buyer);
        assertEquals(200, po.getStatusCode().value(), String.valueOf(po.getBody()));
        long poId = ((Number) data(po).get("id")).longValue();
        long poItemId = ((Number) ((List<Map<String, Object>>) data(po).get("items")).get(0).get("id")).longValue();

        assertEquals(200, post("/api/erp/purchase-orders/" + poId + "/submit", null, buyer).getStatusCode().value());
        assertEquals(200, post("/api/erp/purchase-orders/" + poId + "/approve", null, finance).getStatusCode().value());

        ResponseEntity<Map> part = post("/api/erp/purchase-orders/" + poId + "/receive",
                Map.of("items", List.of(Map.of("itemId", poItemId, "quantity", 4))), warehouse);
        assertEquals(200, part.getStatusCode().value(), String.valueOf(part.getBody()));
        assertEquals("PARTIAL_RECEIVED", data(part).get("status"));
        assertEquals(4, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", skuId).get("stock")).intValue());

        ResponseEntity<Map> rest = post("/api/erp/purchase-orders/" + poId + "/receive",
                Map.of("items", List.of(Map.of("itemId", poItemId, "quantity", 6))), warehouse);
        assertEquals(200, rest.getStatusCode().value(), String.valueOf(rest.getBody()));
        assertEquals("RECEIVED", data(rest).get("status"));
        assertEquals(10, ((Number) db.row("SELECT stock FROM inventory WHERE sku_id = ?", skuId).get("stock")).intValue());
        assertNotNull(db.row("SELECT id FROM purchase_order WHERE id = ? AND status = 'RECEIVED'", poId));
    }
}
