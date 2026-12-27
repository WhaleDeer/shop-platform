package com.shopplatform.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;

@RestController
@RequestMapping("/api/pay/callback")
public class PayCallbackController {

    private static final Logger log = LoggerFactory.getLogger(PayCallbackController.class);

    private final SimChannelService simChannelService;
    private final PaymentService paymentService;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public PayCallbackController(SimChannelService simChannelService, PaymentService paymentService,
                                 StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.simChannelService = simChannelService;
        this.paymentService = paymentService;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/{channel}")
    public ResponseEntity<String> callback(@PathVariable String channel,
                                           @RequestHeader(value = "X-Sim-Signature", required = false) String signature,
                                           @RequestHeader(value = "X-Sim-Timestamp", required = false) String timestampHeader,
                                           @RequestHeader(value = "X-Sim-Nonce", required = false) String nonce,
                                           @RequestBody(required = false) String rawBody) {
        if (!"SIM_ALIPAY".equals(channel) && !"SIM_WECHAT".equals(channel)) {
            return badRequest();
        }
        if (signature == null || timestampHeader == null || nonce == null || nonce.isBlank() || rawBody == null) {
            return badRequest();
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException e) {
            return badRequest();
        }
        long now = Instant.now().getEpochSecond();
        if (Math.abs(now - timestamp) > 300) {
            return badRequest();
        }
        String expected = simChannelService.sign(timestamp, nonce, rawBody);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
            return badRequest();
        }
        String nonceKey = "sim:nonce:" + nonce;
        // nonce 重放：已成功处理过的通知直接返回 SUCCESS 不重复处理
        if (Boolean.TRUE.equals(redis.hasKey(nonceKey))) {
            return ResponseEntity.ok("SUCCESS");
        }
        try {
            JsonNode node = objectMapper.readTree(rawBody);
            String bizType = node.path("bizType").asText();
            String outTradeNo = node.path("outTradeNo").asText();
            String channelTradeNo = node.path("channelTradeNo").asText();
            String payloadChannel = node.path("channel").asText();
            String status = node.path("status").asText();
            BigDecimal amount = new BigDecimal(node.path("amount").asText());
            if (!channel.equals(payloadChannel)) {
                return badRequest();
            }
            paymentService.handleCallback(bizType, outTradeNo, channelTradeNo, channel, amount, status);
        } catch (Exception e) {
            // 处理失败时不记录 nonce，允许通知方重试
            log.error("模拟支付回调处理失败 channel={} body={}", channel, rawBody, e);
            return ResponseEntity.status(500).contentType(MediaType.TEXT_PLAIN).body("FAIL");
        }
        redis.opsForValue().setIfAbsent(nonceKey, "1", Duration.ofSeconds(600));
        return ResponseEntity.ok("SUCCESS");
    }

    private ResponseEntity<String> badRequest() {
        return ResponseEntity.badRequest().contentType(MediaType.TEXT_PLAIN).body("FAIL");
    }
}
