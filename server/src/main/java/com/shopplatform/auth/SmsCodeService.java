package com.shopplatform.auth;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopplatform.common.BizException;
import com.shopplatform.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class SmsCodeService {

    private static final Logger log = LoggerFactory.getLogger(SmsCodeService.class);
    private static final String DEV_LOG_KEY = "auth:sms:dev:log";
    private static final int DEV_LOG_LIMIT = 50;

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final boolean exposeDevCode;

    public SmsCodeService(StringRedisTemplate redis, ObjectMapper objectMapper,
                          @Value("${app.expose-dev-code:false}") boolean exposeDevCode) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.exposeDevCode = exposeDevCode;
    }

    public Map<String, Object> send(String phone, String scene) {
        if (phone == null || !phone.matches("^1\\d{10}$")) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "手机号格式不正确");
        }
        if (!"REGISTER".equals(scene) && !"RESET_PASSWORD".equals(scene)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "验证码场景无效");
        }
        String coolKey = "auth:sms:cool:" + phone;
        Boolean ok = redis.opsForValue().setIfAbsent(coolKey, "1", Duration.ofSeconds(60));
        if (!Boolean.TRUE.equals(ok)) {
            throw new BizException(ErrorCode.SMS_TOO_FREQUENT);
        }
        String code = String.format("%06d", ThreadLocalRandom.current().nextInt(1000000));
        redis.opsForValue().set("auth:sms:" + scene + ":" + phone, code, Duration.ofMinutes(5));
        String maskedPhone = phone.substring(0, 3) + "****" + phone.substring(7);
        if (exposeDevCode) {
            log.info("[SMS-DEV] scene={} phone={} code={}", scene, maskedPhone, code);
            recordDevLog(phone, scene, code);
        } else {
            log.warn("[SMS] scene={} phone={} 短信通道未接入，验证码未真实发送（请配置短信服务商后上线注册功能）", scene, maskedPhone);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sent", true);
        if (exposeDevCode) {
            data.put("devCode", code);
        }
        return data;
    }

    public void verify(String phone, String scene, String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "验证码不能为空");
        }
        String key = "auth:sms:" + scene + ":" + phone;
        String tryKey = "auth:sms:try:" + scene + ":" + phone;
        String saved = redis.opsForValue().get(key);
        if (saved == null || !saved.equals(code)) {
            Long attempts = redis.opsForValue().increment(tryKey);
            if (attempts != null && attempts == 1) {
                redis.expire(tryKey, Duration.ofMinutes(5));
            }
            if (attempts != null && attempts >= 5) {
                redis.delete(key);
                redis.delete(tryKey);
                throw new BizException(ErrorCode.VALIDATION_ERROR, "验证码错误次数过多，请重新获取验证码");
            }
            throw new BizException(ErrorCode.VALIDATION_ERROR, "验证码错误或已过期");
        }
        // 验证通过：重置错误计数；验证码在 5 分钟有效期内保持可重复使用，不因单次提交而失效
        redis.delete(tryKey);
    }

    /**
     * 开发模式专用：最近 50 条验证码记录，供管理后台「短信验证码(开发)」页面查看。
     */
    public List<Map<String, Object>> devLogs() {
        if (!exposeDevCode) {
            throw new BizException(ErrorCode.NOT_FOUND, "仅开发模式可用");
        }
        List<String> rawList = redis.opsForList().range(DEV_LOG_KEY, 0, DEV_LOG_LIMIT - 1);
        List<Map<String, Object>> result = new ArrayList<>();
        if (rawList == null) {
            return result;
        }
        for (String raw : rawList) {
            try {
                Map<String, Object> entry = objectMapper.readValue(raw, new TypeReference<Map<String, Object>>() {
                });
                String saved = redis.opsForValue().get("auth:sms:" + entry.get("scene") + ":" + entry.get("phone"));
                entry.put("usable", saved != null && saved.equals(entry.get("code")));
                result.add(entry);
            } catch (Exception ignored) {
                // 忽略损坏记录
            }
        }
        return result;
    }

    private void recordDevLog(String phone, String scene, String code) {
        try {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("phone", phone);
            entry.put("scene", scene);
            entry.put("code", code);
            entry.put("sentAt", OffsetDateTime.now(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli());
            entry.put("expireAt", System.currentTimeMillis() + 5 * 60 * 1000L);
            redis.opsForList().leftPush(DEV_LOG_KEY, objectMapper.writeValueAsString(entry));
            redis.opsForList().trim(DEV_LOG_KEY, 0, DEV_LOG_LIMIT - 1);
            redis.expire(DEV_LOG_KEY, Duration.ofDays(1));
        } catch (Exception e) {
            log.warn("记录开发模式短信验证码失败: {}", e.getMessage());
        }
    }
}
