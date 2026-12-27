package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ErpPermissionTest extends BaseIntegrationTest {

    @Test
    void erpRolesAndFinanceAreSeparated() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("ERP权限测试店", "erp_perm_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "权限测试商品", "ERP-PERM-SKU", "10.00", 5);
        String buyer = createErpStaff(shop.merchantId(), "perm_buyer", "PURCHASER");
        String finance = createErpStaff(shop.merchantId(), "perm_finance", "FINANCE");
        String warehouse = createErpStaff(shop.merchantId(), "perm_warehouse", "WAREHOUSE");

        // 供应商只有采购员能维护
        assertEquals(403, post("/api/erp/suppliers", Map.of("name", "无权供应商"), finance).getStatusCode().value());
        assertEquals(403, post("/api/erp/suppliers", Map.of("name", "无权供应商"), warehouse).getStatusCode().value());
        ResponseEntity<Map> supplier = post("/api/erp/suppliers", Map.of("name", "权限供应商"), buyer);
        assertEquals(200, supplier.getStatusCode().value(), String.valueOf(supplier.getBody()));
        long supplierId = ((Number) data(supplier).get("id")).longValue();

        Map<String, Object> poBody = Map.of("supplierId", supplierId, "warehouseId", shop.warehouseId(), "remark", "权限测试",
                "items", List.of(Map.of("skuId", skuId, "quantity", 5, "unitCost", "2.00")));

        // 采购单只能采购员创建和提交
        assertEquals(403, post("/api/erp/purchase-orders", poBody, finance).getStatusCode().value());
        assertEquals(403, post("/api/erp/purchase-orders", poBody, warehouse).getStatusCode().value());
        ResponseEntity<Map> po = post("/api/erp/purchase-orders", poBody, buyer);
        assertEquals(200, po.getStatusCode().value(), String.valueOf(po.getBody()));
        long poId = ((Number) data(po).get("id")).longValue();
        long poItemId = ((Number) ((List<Map<String, Object>>) data(po).get("items")).get(0).get("id")).longValue();

        assertEquals(403, post("/api/erp/purchase-orders/" + poId + "/submit", null, finance).getStatusCode().value());
        assertEquals(403, post("/api/erp/purchase-orders/" + poId + "/submit", null, warehouse).getStatusCode().value());
        assertEquals(200, post("/api/erp/purchase-orders/" + poId + "/submit", null, buyer).getStatusCode().value());

        // 采购审批只能财务
        assertEquals(403, post("/api/erp/purchase-orders/" + poId + "/approve", null, buyer).getStatusCode().value());
        assertEquals(403, post("/api/erp/purchase-orders/" + poId + "/approve", null, warehouse).getStatusCode().value());
        assertEquals(200, post("/api/erp/purchase-orders/" + poId + "/approve", null, finance).getStatusCode().value());

        // 收货只能仓管
        Map<String, Object> receiveBody = Map.of("items", List.of(Map.of("itemId", poItemId, "quantity", 5)));
        assertEquals(403, post("/api/erp/purchase-orders/" + poId + "/receive", receiveBody, buyer).getStatusCode().value());
        assertEquals(403, post("/api/erp/purchase-orders/" + poId + "/receive", receiveBody, finance).getStatusCode().value());
        assertEquals(200, post("/api/erp/purchase-orders/" + poId + "/receive", receiveBody, warehouse).getStatusCode().value());

        // 库存调整和货位只能仓管
        Map<String, Object> adjustBody = Map.of("warehouseId", shop.warehouseId(), "skuId", skuId, "type", "OTHER_IN", "quantity", 1, "remark", "权限测试");
        assertEquals(403, post("/api/erp/inventory/adjust", adjustBody, buyer).getStatusCode().value());
        assertEquals(403, post("/api/erp/inventory/adjust", adjustBody, finance).getStatusCode().value());
        assertEquals(200, post("/api/erp/inventory/adjust", adjustBody, warehouse).getStatusCode().value());
        long inventoryId = ((Number) db.row("SELECT id FROM inventory WHERE warehouse_id = ? AND sku_id = ?", shop.warehouseId(), skuId).get("id")).longValue();
        assertEquals(403, put("/api/erp/inventory/" + inventoryId + "/bin-code", Map.of("binCode", "B-02"), buyer).getStatusCode().value());
        assertEquals(403, put("/api/erp/inventory/" + inventoryId + "/bin-code", Map.of("binCode", "B-02"), finance).getStatusCode().value());
        assertEquals(200, put("/api/erp/inventory/" + inventoryId + "/bin-code", Map.of("binCode", "B-02"), warehouse).getStatusCode().value());

        // 财务接口只对财务和店主开放
        assertEquals(403, get("/api/finance/wallet", buyer).getStatusCode().value());
        assertEquals(403, get("/api/finance/wallet", warehouse).getStatusCode().value());
        assertEquals(200, get("/api/finance/wallet", finance).getStatusCode().value());
        assertEquals(200, get("/api/finance/wallet", shop.ownerToken()).getStatusCode().value());
    }

    @Test
    void purchaseOrderValidatesSupplierSkuAndDuplicates() {
        long cat = createCategoryL2();
        ShopFixture shop = createShop("采购校验店", "po_validate_owner");
        long skuId = createProductWithSku(shop.merchantId(), shop.warehouseId(), cat, "校验商品", "PO-VALIDATE-SKU", "10.00", 5);
        String buyer = createErpStaff(shop.merchantId(), "po_validate_buyer", "PURCHASER");

        ResponseEntity<Map> supplier = post("/api/erp/suppliers", Map.of("name", "校验供应商"), buyer);
        long supplierId = ((Number) data(supplier).get("id")).longValue();
        assertEquals(400, put("/api/erp/suppliers/" + supplierId, Map.of("name", "校验供应商", "status", "INVALID"), buyer).getStatusCode().value());

        // 重复 SKU 行拒绝
        ResponseEntity<Map> dup = post("/api/erp/purchase-orders", Map.of(
                "supplierId", supplierId, "warehouseId", shop.warehouseId(), "remark", "重复",
                "items", List.of(Map.of("skuId", skuId, "quantity", 1, "unitCost", "2.00"),
                        Map.of("skuId", skuId, "quantity", 2, "unitCost", "2.00"))), buyer);
        assertEquals(400, dup.getStatusCode().value());
        assertEquals("VALIDATION_ERROR", errorCode(dup));

        // 停用供应商拒绝
        assertEquals(200, put("/api/erp/suppliers/" + supplierId, Map.of("name", "校验供应商", "status", "DISABLE"), buyer).getStatusCode().value());
        ResponseEntity<Map> disabled = post("/api/erp/purchase-orders", Map.of(
                "supplierId", supplierId, "warehouseId", shop.warehouseId(), "remark", "停用供应商",
                "items", List.of(Map.of("skuId", skuId, "quantity", 1, "unitCost", "2.00"))), buyer);
        assertEquals(400, disabled.getStatusCode().value());
        assertEquals("VALIDATION_ERROR", errorCode(disabled));
    }
}
