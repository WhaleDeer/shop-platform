package com.shopplatform.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import com.shopplatform.security.AuthPrincipal;
import com.shopplatform.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    private static final DefaultRedisScript<String> CONSUME_REFRESH = new DefaultRedisScript<>(
            "local v = redis.call('GET', KEYS[1]) if v then redis.call('DEL', KEYS[1]) end return v", String.class);

    private final AccountMapper accountMapper;
    private final Db db;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SmsCodeService smsCodeService;
    private final StringRedisTemplate redis;

    public AuthService(AccountMapper accountMapper, Db db, PasswordEncoder passwordEncoder,
                       JwtService jwtService, SmsCodeService smsCodeService, StringRedisTemplate redis) {
        this.accountMapper = accountMapper;
        this.db = db;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.smsCodeService = smsCodeService;
        this.redis = redis;
    }

    public void validatePassword(String password) {
        if (password == null || password.length() < 8 || !password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "密码至少 8 位且需包含字母和数字");
        }
    }

    public Map<String, Object> register(String phone, String code, String password, String nickname) {
        if (phone == null || !phone.matches("^1\\d{10}$")) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "手机号格式不正确");
        }
        smsCodeService.verify(phone, "REGISTER", code);
        validatePassword(password);
        Long exists = db.count("SELECT count(*) FROM account WHERE phone = ? OR login_name = ?", phone, phone);
        if (exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "手机号已注册");
        }
        Account account = new Account();
        account.setLoginName(phone);
        account.setPhone(phone);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setNickname(nickname != null && !nickname.isBlank() ? nickname.trim() : "用户" + phone.substring(7));
        account.setStatus("ACTIVE");
        accountMapper.insert(account);
        return issueTokens(account.getId());
    }

    public Map<String, Object> login(String loginName, String password) {
        if (loginName == null || loginName.isBlank() || password == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "账号和密码不能为空");
        }
        String failKey = "auth:fail:" + loginName;
        String failVal = redis.opsForValue().get(failKey);
        if (failVal != null && Long.parseLong(failVal) >= 5) {
            throw new BizException(ErrorCode.LOGIN_LOCKED);
        }
        Account account = accountMapper.selectOne(new LambdaQueryWrapper<Account>()
                .eq(Account::getLoginName, loginName));
        if (account == null || !passwordEncoder.matches(password, account.getPasswordHash())) {
            Long count = redis.opsForValue().increment(failKey);
            if (count != null && count == 1) {
                redis.expire(failKey, Duration.ofMinutes(10));
            }
            if (count != null && count >= 5) {
                throw new BizException(ErrorCode.LOGIN_LOCKED);
            }
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号或密码错误");
        }
        if (!"ACTIVE".equals(account.getStatus())) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已被禁用");
        }
        redis.delete(failKey);
        return issueTokens(account.getId());
    }

    public Map<String, Object> refresh(String refreshToken) {
        Claims claims = parseRefresh(refreshToken);
        String jti = jwtService.jti(claims);
        Long accountId = jwtService.accountId(claims);
        String key = "auth:refresh:" + jti;
        String saved = redis.execute(CONSUME_REFRESH, List.of(key));
        if (saved == null || !saved.equals(String.valueOf(accountId))) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "刷新令牌已失效");
        }
        redis.opsForSet().remove(accountRefreshKey(accountId), jti);
        Account account = accountMapper.selectById(accountId);
        if (account == null || !"ACTIVE".equals(account.getStatus())) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号不可用");
        }
        return issueTokens(accountId);
    }

    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        try {
            Claims claims = jwtService.parse(refreshToken);
            if ("refresh".equals(jwtService.tokenType(claims))) {
                String jti = jwtService.jti(claims);
                Long accountId = jwtService.accountId(claims);
                redis.delete("auth:refresh:" + jti);
                if (accountId != null) {
                    redis.opsForSet().remove(accountRefreshKey(accountId), jti);
                }
            }
        } catch (JwtException | IllegalArgumentException ignored) {
            // 无效令牌忽略
        }
    }

    /**
     * 吊销账号下所有 refresh token（修改密码、重置密码、禁用账号时调用）。
     */
    public void revokeSessions(long accountId) {
        String setKey = accountRefreshKey(accountId);
        java.util.Set<String> jtis = redis.opsForSet().members(setKey);
        if (jtis != null && !jtis.isEmpty()) {
            List<String> keys = jtis.stream().map(jti -> "auth:refresh:" + jti).toList();
            redis.delete(keys);
        }
        redis.delete(setKey);
    }

    private static String accountRefreshKey(long accountId) {
        return "auth:account-refresh:" + accountId;
    }

    private Claims parseRefresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "缺少刷新令牌");
        }
        try {
            Claims claims = jwtService.parse(refreshToken);
            if (!"refresh".equals(jwtService.tokenType(claims))) {
                throw new BizException(ErrorCode.UNAUTHORIZED, "刷新令牌无效");
            }
            return claims;
        } catch (JwtException | IllegalArgumentException e) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "刷新令牌无效");
        }
    }

    private Map<String, Object> issueTokens(Long accountId) {
        String accessToken = jwtService.createAccessToken(accountId);
        String jti = UUID.randomUUID().toString();
        String refreshToken = jwtService.createRefreshToken(accountId, jti);
        Duration ttl = Duration.ofSeconds(jwtService.refreshTtlSeconds());
        redis.opsForValue().set("auth:refresh:" + jti, String.valueOf(accountId), ttl);
        String setKey = accountRefreshKey(accountId);
        redis.opsForSet().add(setKey, jti);
        redis.expire(setKey, ttl);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accessToken", accessToken);
        result.put("refreshToken", refreshToken);
        result.put("profile", profile(accountId));
        return result;
    }

    public Map<String, Object> me() {
        AuthPrincipal p = AuthContext.requireLogin();
        return profile(p.accountId());
    }

    public Map<String, Object> profile(Long accountId) {
        Account account = accountMapper.selectById(accountId);
        if (account == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accountId", account.getId());
        result.put("loginName", account.getLoginName());
        result.put("nickname", account.getNickname());
        result.put("avatarUrl", account.getAvatarUrl());
        result.put("adminLevel", account.getAdminLevel());
        Map<String, Object> staff = db.row(
                "SELECT ms.merchant_id, m.shop_name, m.status AS merchant_status, m.open_status, ms.dept, ms.staff_role, ms.status AS staff_status "
                        + "FROM merchant_staff ms JOIN merchant m ON m.id = ms.merchant_id WHERE ms.account_id = ?", accountId);
        result.put("merchantStatus", staff == null ? null : staff.get("merchantStatus"));
        boolean backendVisible = staff != null
                && ("APPROVED".equals(staff.get("merchantStatus")) || "FROZEN".equals(staff.get("merchantStatus")));
        if (backendVisible) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("merchantId", staff.get("merchantId"));
            s.put("merchantName", staff.get("shopName"));
            s.put("status", staff.get("merchantStatus"));
            s.put("openStatus", staff.get("openStatus"));
            s.put("dept", staff.get("dept"));
            s.put("staffRole", staff.get("staffRole"));
            s.put("staffStatus", staff.get("staffStatus"));
            result.put("staff", s);
        } else {
            result.put("staff", null);
        }
        return result;
    }

    public Map<String, Object> updateMe(String nickname, String avatarUrl) {
        AuthPrincipal p = AuthContext.requireLogin();
        if (nickname != null && !nickname.isBlank()) {
            db.update("UPDATE account SET nickname = ?, updated_at = now() WHERE id = ?", nickname.trim(), p.accountId());
        }
        db.update("UPDATE account SET avatar_url = NULLIF(TRIM(?), ''), updated_at = now() WHERE id = ?",
                avatarUrl == null ? "" : avatarUrl, p.accountId());
        return profile(p.accountId());
    }

    public void changePassword(String oldPassword, String newPassword) {
        AuthPrincipal p = AuthContext.requireLogin();
        Account account = accountMapper.selectById(p.accountId());
        if (account == null || oldPassword == null || !passwordEncoder.matches(oldPassword, account.getPasswordHash())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "原密码错误");
        }
        validatePassword(newPassword);
        db.update("UPDATE account SET password_hash = ?, updated_at = now() WHERE id = ?",
                passwordEncoder.encode(newPassword), p.accountId());
        revokeSessions(p.accountId());
    }
}
