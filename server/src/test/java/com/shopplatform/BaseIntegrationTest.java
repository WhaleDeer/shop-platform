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
}
