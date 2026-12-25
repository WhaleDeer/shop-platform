package com.shopplatform.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopplatform.common.Db;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class SimChannelService {

    private final Db db;
    private final ObjectMapper objectMapper;
    private final String secret;
    private final String baseUrl;

    public SimChannelService(Db db, ObjectMapper objectMapper,
                             @Value("${app.sim.secret}") String secret,
                             @Value("${app.base-url}") String baseUrl) {
        this.db = db;
        this.objectMapper = objectMapper;
        this.secret = secret;
        this.baseUrl = baseUrl;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> accept(String channel, String bizType, String outTradeNo, BigDecimal amount, String result) {
        String tradeStatus = "SUCCESS".equals(result) ? "SUCCESS" : "FAILED";
        String channelTradeNo = "SIM" + System.currentTimeMillis() + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
        long tradeId = db.insert(
                "INSERT INTO sim_channel_trade (channel, biz_type, out_trade_no, channel_trade_no, amount, status) VALUES (?, ?, ?, ?, ?, ?)",
                channel, bizType, outTradeNo, channelTradeNo, amount, tradeStatus);
        long timestamp = Instant.now().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("bizType", bizType);
        payload.put("outTradeNo", outTradeNo);
        payload.put("channelTradeNo", channelTradeNo);
        payload.put("channel", channel);
        payload.put("amount", amount);
        payload.put("status", tradeStatus);
        payload.put("timestamp", timestamp);
        payload.put("nonce", nonce);
        String rawBody;
        try {
            rawBody = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            throw new IllegalStateException("模拟网关载荷序列化失败", e);
        }
        String signature = sign(timestamp, nonce, rawBody);
        db.insert("INSERT INTO sim_channel_notify (trade_id, payload, signature, timestamp, nonce, status, attempts, next_retry_at) "
                + "VALUES (?, ?, ?, ?, ?, 'PENDING', 0, now())", tradeId, rawBody, signature, timestamp, nonce);
        return db.row("SELECT * FROM sim_channel_trade WHERE id = ?", tradeId);
    }

    public String sign(long timestamp, String nonce, String rawBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal((timestamp + "." + nonce + "." + rawBody).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 签名失败", e);
        }
    }

    public String getBaseUrl() {
        return baseUrl;
    }
}
