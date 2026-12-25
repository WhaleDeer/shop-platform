package com.shopplatform.auth;

import com.shopplatform.common.BizException;
import com.shopplatform.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class SmsCodeService {

    private static final Logger log = LoggerFactory.getLogger(SmsCodeService.class);

    private final StringRedisTemplate redis;
    private final boolean exposeDevCode;

    public SmsCodeService(StringRedisTemplate redis,
                          @Value("${app.expose-dev-code:false}") boolean exposeDevCode) {
        this.redis = redis;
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
        log.info("[SMS] scene={} phone={} code={}", scene, phone, code);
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
        String saved = redis.opsForValue().get(key);
        if (saved == null || !saved.equals(code)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "验证码错误或已过期");
        }
        redis.delete(key);
    }
}
