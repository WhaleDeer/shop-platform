package com.shopplatform;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionSecurityTest extends BaseIntegrationTest {

    private record Tokens(String accessToken, String refreshToken) {
    }

    private Tokens loginTokens(String loginName, String password) {
        ResponseEntity<Map> resp = post("/api/auth/login", Map.of("loginName", loginName, "password", password), null);
        assertEquals(200, resp.getStatusCode().value(), String.valueOf(resp.getBody()));
        return new Tokens((String) data(resp).get("accessToken"), (String) data(resp).get("refreshToken"));
    }

    @Test
    void changePasswordRevokesSessionsAndLogoutWithoutAccess() {
        createAccountFast("sess_chg");
        Tokens first = loginTokens("sess_chg", "User@123456");
        ResponseEntity<Map> changed = put("/api/auth/me/password",
                Map.of("oldPassword", "User@123456", "newPassword", "NewPass@123"), first.accessToken());
        assertEquals(200, changed.getStatusCode().value(), String.valueOf(changed.getBody()));
        assertEquals(401, post("/api/auth/refresh", Map.of("refreshToken", first.refreshToken()), null).getStatusCode().value());
        assertEquals(401, post("/api/auth/login", Map.of("loginName", "sess_chg", "password", "User@123456"), null).getStatusCode().value());

        Tokens second = loginTokens("sess_chg", "NewPass@123");
        // 不携带 access token，仅凭 refresh token 也能完成登出吊销
        ResponseEntity<Map> logout = post("/api/auth/logout", Map.of("refreshToken", second.refreshToken()), null);
        assertEquals(200, logout.getStatusCode().value());
        assertEquals(401, post("/api/auth/refresh", Map.of("refreshToken", second.refreshToken()), null).getStatusCode().value());
    }

    @Test
    void concurrentRefreshOnlyOneSucceeds() throws Exception {
        createAccountFast("sess_race");
        Tokens tokens = loginTokens("sess_race", "User@123456");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<ResponseEntity<Map>> a = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return post("/api/auth/refresh", Map.of("refreshToken", tokens.refreshToken()), null);
            });
            Future<ResponseEntity<Map>> b = pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return post("/api/auth/refresh", Map.of("refreshToken", tokens.refreshToken()), null);
            });
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            int ok = 0;
            int denied = 0;
            for (Future<ResponseEntity<Map>> f : new Future[]{a, b}) {
                int status = f.get(10, TimeUnit.SECONDS).getStatusCode().value();
                if (status == 200) {
                    ok++;
                } else if (status == 401) {
                    denied++;
                }
            }
            assertEquals(1, ok, "并发刷新应只有一个成功");
            assertEquals(1, denied, "并发刷新另一个应失效");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void smsCodeWrongAttemptsInvalidateCode() {
        String phone = "13900000099";
        ResponseEntity<Map> first = post("/api/auth/sms-code", Map.of("phone", phone, "scene", "REGISTER"), null);
        assertEquals(200, first.getStatusCode().value());
        String code = String.valueOf(data(first).get("devCode"));
        String wrong = "000000".equals(code) ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            ResponseEntity<Map> resp = post("/api/auth/register",
                    Map.of("phone", phone, "code", wrong, "password", "User@123456"), null);
            assertEquals(400, resp.getStatusCode().value(), "第 " + (i + 1) + " 次错误应 400");
        }
        // 连续错误 5 次后正确验证码也失效，必须重新获取
        ResponseEntity<Map> locked = post("/api/auth/register",
                Map.of("phone", phone, "code", code, "password", "User@123456"), null);
        assertEquals(400, locked.getStatusCode().value());
        assertEquals(0L, db.count("SELECT count(*) FROM account WHERE login_name = ?", phone));

        // 清除发送冷却后重新获取新码可正常注册
        redis.delete("auth:sms:cool:" + phone);
        ResponseEntity<Map> second = post("/api/auth/sms-code", Map.of("phone", phone, "scene", "REGISTER"), null);
        assertEquals(200, second.getStatusCode().value());
        String newCode = String.valueOf(data(second).get("devCode"));
        ResponseEntity<Map> registered = post("/api/auth/register",
                Map.of("phone", phone, "code", newCode, "password", "User@123456", "nickname", "新用户"), null);
        assertEquals(200, registered.getStatusCode().value(), String.valueOf(registered.getBody()));
    }

    @Test
    void staffResetPasswordAndDisableRevokeTokens() {
        ShopFixture shop = createShop("会话测试店", "sess_owner");
        createMerchantStaff(shop.merchantId(), "sess_ops", "OPERATOR");
        Tokens opsTokens = loginTokens("sess_ops", "User@123456");
        long staffId = db.count("SELECT ms.id FROM merchant_staff ms JOIN account a ON a.id = ms.account_id WHERE a.login_name = 'sess_ops'");
        ResponseEntity<Map> reset = put("/api/merchant/staff/" + staffId + "/password",
                Map.of("newPassword", "Reset@12345"), shop.ownerToken());
        assertEquals(200, reset.getStatusCode().value(), String.valueOf(reset.getBody()));
        assertEquals(401, post("/api/auth/refresh", Map.of("refreshToken", opsTokens.refreshToken()), null).getStatusCode().value());
        loginTokens("sess_ops", "Reset@12345");

        createMerchantStaff(shop.merchantId(), "sess_ops2", "OPERATOR");
        Tokens ops2 = loginTokens("sess_ops2", "User@123456");
        long staffId2 = db.count("SELECT ms.id FROM merchant_staff ms JOIN account a ON a.id = ms.account_id WHERE a.login_name = 'sess_ops2'");
        ResponseEntity<Map> disabled = put("/api/merchant/staff/" + staffId2,
                Map.of("status", "DISABLED"), shop.ownerToken());
        assertEquals(200, disabled.getStatusCode().value());
        assertEquals(401, post("/api/auth/refresh", Map.of("refreshToken", ops2.refreshToken()), null).getStatusCode().value());
    }

    @Test
    void profileAvatarCanBeClearedAndNicknameLengthValidated() {
        UserFixture user = createUser("profile_user");
        ResponseEntity<Map> set = put("/api/auth/me",
                Map.of("nickname", "新昵称", "avatarUrl", "/uploads/a.jpg"), user.token());
        assertEquals(200, set.getStatusCode().value());
        assertNotNull(data(set).get("avatarUrl"));
        ResponseEntity<Map> cleared = put("/api/auth/me", Map.of("nickname", "新昵称", "avatarUrl", ""), user.token());
        assertEquals(200, cleared.getStatusCode().value());
        assertNull(data(cleared).get("avatarUrl"));

        ResponseEntity<Map> tooLong = put("/api/auth/me", Map.of("nickname", "a".repeat(65)), user.token());
        assertEquals(400, tooLong.getStatusCode().value());
    }
}
