package com.shopplatform.payment;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/pay")
public class PayController {

    private final PaymentService paymentService;
    private final Db db;

    public PayController(PaymentService paymentService, Db db) {
        this.paymentService = paymentService;
        this.db = db;
    }

    public record PayOrderReq(@NotBlank String channel) {
    }

    public record SimTradeReq(@NotBlank String bizType, @NotBlank String bizNo, @NotBlank String result) {
    }

    @PostMapping("/order/{orderNo}")
    @Audit(module = "payment", action = "pay-order")
    public ApiResponse<Map<String, Object>> payOrder(@PathVariable String orderNo, @Valid @RequestBody PayOrderReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(paymentService.initiate(userId, orderNo, req.channel()));
    }

    @GetMapping("/{paymentNo}")
    public ApiResponse<Map<String, Object>> payment(@PathVariable String paymentNo) {
        Long userId = AuthContext.requireLogin().accountId();
        Map<String, Object> payment = db.row(
                "SELECT p.*, o.order_no, o.status AS order_status FROM payment p JOIN trade_order o ON o.id = p.order_id "
                        + "WHERE p.payment_no = ? AND p.user_id = ?", paymentNo, userId);
        if (payment == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "支付单不存在");
        }
        return ApiResponse.ok(payment);
    }

    @PostMapping("/sim/trades")
    @Audit(module = "payment", action = "sim-trade")
    public ApiResponse<Map<String, Object>> simTrade(@Valid @RequestBody SimTradeReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(paymentService.simTrade(userId, req.bizType(), req.bizNo(), req.result()));
    }
}
