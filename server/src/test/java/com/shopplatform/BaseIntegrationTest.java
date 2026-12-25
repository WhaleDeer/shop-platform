package com.shopplatform;

import com.shopplatform.common.Db;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

    private static final List<String> BUSINESS_TABLES = List.of(
            "account", "merchant", "merchant_staff", "user_address", "user_favorite", "wallet", "wallet_transaction",
            "category", "spu", "sku", "inventory", "warehouse", "stock_movement", "supplier", "purchase_order",
            "purchase_order_item", "stocktake", "stocktake_item", "cart_item", "trade_order", "trade_order_item",
            "trade_order_log", "shipment", "product_review", "coupon", "user_coupon", "promotion", "seckill_activity", "after_sale",
            "payment", "refund", "recharge", "sim_channel_trade", "sim_channel_notify", "merchant_ledger",
            "settlement", "withdrawal", "reconciliation_batch", "reconciliation_item", "audit_log"
    );

    @Autowired
    protected TestRestTemplate rest;
    @Autowired
    protected Db db;
    @Autowired
    protected StringRedisTemplate redis;
    @Autowired
    protected PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        db.update("TRUNCATE TABLE " + String.join(", ", BUSINESS_TABLES) + " RESTART IDENTITY CASCADE");
        db.update("DELETE FROM platform_config WHERE key NOT IN ('default_commission_rate','order_timeout_minutes','auto_complete_days','after_sale_days','site_name')");
        db.update("UPDATE platform_config SET value = '0.0500' WHERE key = 'default_commission_rate'");
        db.update("UPDATE platform_config SET value = '30' WHERE key = 'order_timeout_minutes'");
        db.update("UPDATE platform_config SET value = '7' WHERE key = 'auto_complete_days'");
        db.update("UPDATE platform_config SET value = '7' WHERE key = 'after_sale_days'");
        redis.execute((RedisCallback<Object>) conn -> {
            conn.serverCommands().flushDb();
            return null;
        });
    }

    protected HttpHeaders headers(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            h.setBearerAuth(token);
        }
        return h;
    }

    @SuppressWarnings("unchecked")
    protected ResponseEntity<Map> get(String path, String token) {
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers(token)), Map.class);
    }

    @SuppressWarnings("unchecked")
    protected ResponseEntity<Map> post(String path, Object body, String token) {
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers(token)), Map.class);
    }

    @SuppressWarnings("unchecked")
    protected ResponseEntity<Map> put(String path, Object body, String token) {
        return rest.exchange(path, HttpMethod.PUT, new HttpEntity<>(body, headers(token)), Map.class);
    }

    @SuppressWarnings("unchecked")
    protected ResponseEntity<Map> delete(String path, String token) {
        return rest.exchange(path, HttpMethod.DELETE, new HttpEntity<>(headers(token)), Map.class);
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> data(ResponseEntity<Map> resp) {
        return (Map<String, Object>) resp.getBody().get("data");
    }

    protected String errorCode(ResponseEntity<Map> resp) {
        return (String) resp.getBody().get("errorCode");
    }

    protected long createAccount(String loginName, String password, String adminLevel) {
        return db.insert("INSERT INTO account (login_name, password_hash, nickname, admin_level, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                loginName, passwordEncoder.encode(password), loginName, adminLevel);
    }

    private String cachedUserHash;

    /**
     * 批量测试账号：复用同一 BCrypt 哈希（密码 User@123456），避免大量账号编码耗时。
     */
    protected long createAccountFast(String loginName) {
        if (cachedUserHash == null) {
            cachedUserHash = passwordEncoder.encode("User@123456");
        }
        return db.insert("INSERT INTO account (login_name, password_hash, nickname, status) VALUES (?, ?, ?, 'ACTIVE')",
                loginName, cachedUserHash, loginName);
    }

    protected String login(String loginName, String password) {
        ResponseEntity<Map> resp = post("/api/auth/login", Map.of("loginName", loginName, "password", password), null);
        if (resp.getStatusCode().value() != 200) {
            throw new IllegalStateException("login failed for " + loginName + ": " + resp.getBody());
        }
        return (String) data(resp).get("accessToken");
    }

    protected String adminToken() {
        db.update("DELETE FROM account WHERE login_name = 'admin'");
        createAccount("admin", "Admin@123456", "SUPER");
        return login("admin", "Admin@123456");
    }

    protected record ShopFixture(long merchantId, long warehouseId, long ownerAccountId, String ownerToken) {
    }

    protected record UserFixture(long userId, long addressId, String token) {
    }

    protected long createCategoryL2() {
        long l1 = db.insert("INSERT INTO category (parent_id, name, level, sort, status) VALUES (NULL, '测试一级', 1, 0, 'ENABLE')");
        return db.insert("INSERT INTO category (parent_id, name, level, sort, status) VALUES (?, '测试二级', 2, 0, 'ENABLE')", l1);
    }

    protected ShopFixture createShop(String shopName, String ownerLogin) {
        long accountId = createAccountFast(ownerLogin);
        long merchantId = db.insert(
                "INSERT INTO merchant (shop_name, contact_name, contact_phone, status, commission_rate, open_status, owner_account_id) "
                        + "VALUES (?, ?, '13800000000', 'APPROVED', 0.0500, 'OPEN', ?)", shopName, shopName, accountId);
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, 'MERCHANT', 'OWNER', 'ACTIVE')",
                merchantId, accountId);
        long warehouseId = db.insert("INSERT INTO warehouse (merchant_id, name, code, is_default, status) VALUES (?, '主仓', 'MAIN', true, 'ENABLE')", merchantId);
        db.insert("INSERT INTO wallet (owner_type, owner_id, balance, frozen) VALUES ('MERCHANT', ?, 0, 0)", merchantId);
        return new ShopFixture(merchantId, warehouseId, accountId, login(ownerLogin, "User@123456"));
    }

    protected long createProductWithSku(long merchantId, long warehouseId, long categoryId, String spuName,
                                        String skuCode, String price, int stock) {
        java.math.BigDecimal p = new java.math.BigDecimal(price);
        long spuId = db.insert(
                "INSERT INTO spu (merchant_id, category_id, name, subtitle, status, sales_count, min_price, max_price) "
                        + "VALUES (?, ?, ?, '', 'ON_SALE', 0, ?, ?)", merchantId, categoryId, spuName, p, p);
        long skuId = db.insert(
                "INSERT INTO sku (spu_id, merchant_id, sku_code, name, specs, price, status, warn_stock) "
                        + "VALUES (?, ?, ?, '默认规格', '{}'::jsonb, ?, 'ENABLE', 0)", spuId, merchantId, skuCode, p);
        db.insert("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock, bin_code) VALUES (?, ?, ?, ?, 0, 'A-01')",
                warehouseId, merchantId, skuId, stock);
        db.insert("INSERT INTO stock_movement (movement_no, merchant_id, warehouse_id, sku_id, type, quantity, before_stock, after_stock, ref_type, remark) "
                + "VALUES (?, ?, ?, ?, 'OTHER_IN', ?, 0, ?, 'INIT', '初始库存')",
                "SMINIT-" + skuCode, merchantId, warehouseId, skuId, stock, stock);
        return skuId;
    }

    protected String createErpStaff(long merchantId, String loginName, String role) {
        long accountId = createAccountFast(loginName);
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, 'ERP', ?, 'ACTIVE')",
                merchantId, accountId, role);
        return login(loginName, "User@123456");
    }

    protected String createMerchantStaff(long merchantId, String loginName, String role) {
        long accountId = createAccountFast(loginName);
        db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, 'MERCHANT', ?, 'ACTIVE')",
                merchantId, accountId, role);
        return login(loginName, "User@123456");
    }

    protected ResponseEntity<Map> shipOrder(String erpWarehouseToken, String orderNo) {
        return post("/api/erp/shipments", Map.of("orderNo", orderNo, "logisticsCompanyCode", "SF", "trackingNo", "SF" + orderNo), erpWarehouseToken);
    }

    protected UserFixture createUser(String loginName) {
        long userId = createAccountFast(loginName);
        long addressId = db.insert(
                "INSERT INTO user_address (user_id, receiver, phone, province, city, district, detail, is_default) "
                        + "VALUES (?, '收货人', '13800000000', '测试省', '测试市', '测试区', '测试路 1 号', true)", userId);
        long walletId = db.insert("INSERT INTO wallet (owner_type, owner_id, balance, frozen) VALUES ('USER', ?, 500.00, 0)", userId);
        db.insert("INSERT INTO wallet_transaction (txn_no, wallet_id, type, amount, balance_after, ref_type, remark) "
                + "VALUES (?, ?, 'RECHARGE', 500.00, 500.00, 'INIT', '初始余额')", "WTINIT-" + loginName, walletId);
        return new UserFixture(userId, addressId, login(loginName, "User@123456"));
    }
}
