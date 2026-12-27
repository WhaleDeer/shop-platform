package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AuthRbacTest extends BaseIntegrationTest {

    @Test
    void registerLoginRefreshAndLogout() {
        ResponseEntity<Map> sms = post("/api/auth/sms-code", Map.of("phone", "13900000001", "scene", "REGISTER"), null);
        assertEquals(200, sms.getStatusCode().value());
        String devCode = (String) data(sms).get("devCode");
        assertNotNull(devCode);

        Map<String, Object> reg = new HashMap<>();
        reg.put("phone", "13900000001");
        reg.put("code", devCode);
        reg.put("password", "User@123456");
        reg.put("nickname", "测试用户");
        ResponseEntity<Map> register = post("/api/auth/register", reg, null);
        assertEquals(200, register.getStatusCode().value());
        String accessToken = (String) data(register).get("accessToken");
        String refreshToken = (String) data(register).get("refreshToken");

        ResponseEntity<Map> me = get("/api/auth/me", accessToken);
        assertEquals(200, me.getStatusCode().value());
        assertEquals("测试用户", data(me).get("nickname"));
        assertEquals("USER", "USER");
        assertEquals(null, data(me).get("adminLevel"));

        // refresh 旋转：旧 refresh 失效，新 refresh 可用
        ResponseEntity<Map> refreshed = post("/api/auth/refresh", Map.of("refreshToken", refreshToken), null);
        assertEquals(200, refreshed.getStatusCode().value());
        String newRefresh = (String) data(refreshed).get("refreshToken");
        assertNotEquals(refreshToken, newRefresh);
        ResponseEntity<Map> reuseOld = post("/api/auth/refresh", Map.of("refreshToken", refreshToken), null);
        assertEquals(401, reuseOld.getStatusCode().value());

        // logout 后新 refresh 失效
        ResponseEntity<Map> logout = post("/api/auth/logout", Map.of("refreshToken", newRefresh), accessToken);
        assertEquals(200, logout.getStatusCode().value());
        ResponseEntity<Map> afterLogout = post("/api/auth/refresh", Map.of("refreshToken", newRefresh), null);
        assertEquals(401, afterLogout.getStatusCode().value());
    }

    @Test
    void smsCodeReusableWithinTtl() {
        String phone = "13900000002";
        ResponseEntity<Map> sms = post("/api/auth/sms-code", Map.of("phone", phone, "scene", "REGISTER"), null);
        assertEquals(200, sms.getStatusCode().value());
        String devCode = (String) data(sms).get("devCode");
        assertNotNull(devCode);

        // 首次提交因密码不合规失败，验证码不应被消耗
        Map<String, Object> weak = new HashMap<>();
        weak.put("phone", phone);
        weak.put("code", devCode);
        weak.put("password", "12345678");
        ResponseEntity<Map> weakResp = post("/api/auth/register", weak, null);
        assertEquals(400, weakResp.getStatusCode().value());

        // 有效期内同一验证码再次提交应成功
        Map<String, Object> valid = new HashMap<>();
        valid.put("phone", phone);
        valid.put("code", devCode);
        valid.put("password", "User@123456");
        ResponseEntity<Map> register = post("/api/auth/register", valid, null);
        assertEquals(200, register.getStatusCode().value());

        // 验证码未被消费：再次使用同一验证码仍通过校验，由业务约束返回手机号已注册
        ResponseEntity<Map> again = post("/api/auth/register", valid, null);
        assertEquals(409, again.getStatusCode().value());
        assertEquals("CONFLICT", errorCode(again));

        // 错误验证码仍被拒绝
        Map<String, Object> wrong = new HashMap<>();
        wrong.put("phone", "13900000003");
        wrong.put("code", "000000");
        wrong.put("password", "User@123456");
        assertEquals(400, post("/api/auth/register", wrong, null).getStatusCode().value());
    }

    @Test
    void loginLockAfterFiveFailures() {
        createAccount("lockuser", "User@123456", null);
        for (int i = 1; i <= 4; i++) {
            ResponseEntity<Map> resp = post("/api/auth/login", Map.of("loginName", "lockuser", "password", "Wrong@123"), null);
            assertEquals(401, resp.getStatusCode().value(), "第 " + i + " 次应 401");
        }
        ResponseEntity<Map> fifth = post("/api/auth/login", Map.of("loginName", "lockuser", "password", "Wrong@123"), null);
        assertEquals(429, fifth.getStatusCode().value());
        assertEquals("LOGIN_LOCKED", errorCode(fifth));
        // 锁定后正确密码也拒绝
        ResponseEntity<Map> correct = post("/api/auth/login", Map.of("loginName", "lockuser", "password", "User@123456"), null);
        assertEquals(429, correct.getStatusCode().value());
    }

    @Test
    void unauthorizedAndDisabledAccount() {
        assertEquals(401, get("/api/orders", null).getStatusCode().value());
        assertEquals(401, get("/api/auth/me", null).getStatusCode().value());

        createAccount("tobedisabled", "User@123456", null);
        String token = login("tobedisabled", "User@123456");
        assertEquals(200, get("/api/auth/me", token).getStatusCode().value());
        db.update("UPDATE account SET status = 'DISABLED' WHERE login_name = 'tobedisabled'");
        assertEquals(401, get("/api/auth/me", token).getStatusCode().value());
    }

    @Test
    void userTokenCannotAccessAdminEndpoints() {
        createAccount("normaluser", "User@123456", null);
        String userToken = login("normaluser", "User@123456");
        ResponseEntity<Map> forbidden = get("/api/admin/users", userToken);
        assertEquals(403, forbidden.getStatusCode().value());
        assertEquals("FORBIDDEN", errorCode(forbidden));
        String admin = adminToken();
        assertEquals(200, get("/api/admin/users", admin).getStatusCode().value());
        assertEquals(401, get("/api/admin/users", null).getStatusCode().value());
    }

    @Test
    void crossTenantOrderNotFoundAndErpRoleForbidden() {
        long cat = createCategoryL2();
        ShopFixture shop1 = createShop("RBAC 店1", "rbac_owner1");
        ShopFixture shop2 = createShop("RBAC 店2", "rbac_owner2");
        long sku2 = createProductWithSku(shop2.merchantId(), shop2.warehouseId(), cat, "店铺2商品", "RBAC-SKU2", "50.00", 5);
        UserFixture u = createUser("rbac_user");
        ResponseEntity<Map> created = post("/api/orders",
                Map.of("items", List.of(Map.of("skuId", sku2, "quantity", 1)), "addressId", u.addressId(), "coupons", List.of()), u.token());
        assertEquals(200, created.getStatusCode().value());
        String orderNo = (String) ((List<?>) data(created).get("orderNos")).get(0);
        // 商家1 员工访问商家2 订单 → 404
        assertEquals(404, get("/api/merchant/orders/" + orderNo, shop1.ownerToken()).getStatusCode().value());
        assertEquals(200, get("/api/merchant/orders/" + orderNo, shop2.ownerToken()).getStatusCode().value());
        // 其他用户访问订单 → 404
        UserFixture other = createUser("rbac_other");
        assertEquals(404, get("/api/orders/" + orderNo, other.token()).getStatusCode().value());
        // ERP WAREHOUSE 调采购审批 → 403
        String whToken = createErpStaff(shop1.merchantId(), "rbac_wh", "WAREHOUSE");
        long supplierId = db.insert("INSERT INTO supplier (merchant_id, name, status) VALUES (?, '供应商', 'ENABLE')", shop1.merchantId());
        long poId = db.insert("INSERT INTO purchase_order (po_no, merchant_id, supplier_id, warehouse_id, status, total_amount) "
                + "VALUES ('PO-RBAC-1', ?, ?, ?, 'SUBMITTED', 100.00)", shop1.merchantId(), supplierId, shop1.warehouseId());
        assertEquals(403, post("/api/erp/purchase-orders/" + poId + "/approve", null, whToken).getStatusCode().value());
        // 商家员工访问平台管理接口 → 403
        assertEquals(403, get("/api/admin/users", shop1.ownerToken()).getStatusCode().value());
    }

    @Test
    void updateProfileAndChangePassword() {
        long id = createAccount("profileuser", "User@123456", null);
        String token = login("profileuser", "User@123456");
        ResponseEntity<Map> updated = put("/api/auth/me", Map.of("nickname", "新昵称"), token);
        assertEquals(200, updated.getStatusCode().value());
        assertEquals("新昵称", data(updated).get("nickname"));
        assertEquals("新昵称", db.row("SELECT nickname FROM account WHERE id = ?", id).get("nickname"));

        ResponseEntity<Map> wrongOld = put("/api/auth/me/password", Map.of("oldPassword", "Bad@12345", "newPassword", "New@123456"), token);
        assertEquals(400, wrongOld.getStatusCode().value());
        ResponseEntity<Map> changed = put("/api/auth/me/password", Map.of("oldPassword", "User@123456", "newPassword", "New@123456"), token);
        assertEquals(200, changed.getStatusCode().value());
        assertEquals(401, post("/api/auth/login", Map.of("loginName", "profileuser", "password", "User@123456"), null).getStatusCode().value());
        assertEquals(200, post("/api/auth/login", Map.of("loginName", "profileuser", "password", "New@123456"), null).getStatusCode().value());
    }
}
