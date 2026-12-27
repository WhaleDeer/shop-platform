package com.shopplatform.payment;

import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.common.OrderNoGenerator;
import com.shopplatform.config.ConfigService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class PaymentService {

    private static final Set<String> CHANNELS = Set.of("BALANCE", "SIM_ALIPAY", "SIM_WECHAT");

    private final Db db;
    private final OrderNoGenerator noGen;
    private final ConfigService config;
    private final WalletService walletService;
    private final SimChannelService simChannelService;

    public PaymentService(Db db, OrderNoGenerator noGen, ConfigService config,
                          WalletService walletService, SimChannelService simChannelService) {
        this.db = db;
        this.noGen = noGen;
        this.config = config;
        this.walletService = walletService;
        this.simChannelService = simChannelService;
    }

    // ============ 发起支付 ============

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> initiate(Long userId, String orderNo, String channel) {
        if (channel == null || !CHANNELS.contains(channel)) {
            throw new BizException(ErrorCode.PAYMENT_CHANNEL_INVALID);
        }
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE order_no = ? AND user_id = ? FOR UPDATE", orderNo, userId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if (!"PENDING_PAY".equals(order.get("status"))) {
            throw new BizException(ErrorCode.ORDER_STATUS_INVALID, "订单状态不可支付");
        }
        long orderId = ((Number) order.get("id")).longValue();
        // 先锁定该订单所有待支付单，再确认没有渠道已受理成功的交易，避免关闭后迟到成功回调造成重复支付
        List<Map<String, Object>> pendingPayments = db.rows(
                "SELECT id, payment_no FROM payment WHERE order_id = ? AND status = 'PENDING' FOR UPDATE", orderId);
        for (Map<String, Object> pending : pendingPayments) {
            long paidTrade = db.count(
                    "SELECT count(*) FROM sim_channel_trade WHERE biz_type = 'PAYMENT' AND out_trade_no = ? AND status = 'SUCCESS'",
                    pending.get("paymentNo"));
            if (paidTrade > 0) {
                throw new BizException(ErrorCode.CONFLICT, "订单存在已支付成功的渠道交易，请稍候查看支付结果，勿重复发起支付");
            }
        }
        db.update("UPDATE payment SET status = 'CLOSED', updated_at = now() WHERE order_id = ? AND status = 'PENDING'", orderId);
        BigDecimal amount = MoneyUtils.scale((BigDecimal) order.get("payAmount"));
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "订单金额异常，无法支付");
        }
        String paymentNo = noGen.generate("PAY");
        long paymentId = db.insert("INSERT INTO payment (payment_no, order_id, user_id, amount, channel, status) VALUES (?, ?, ?, ?, ?, 'PENDING')",
                paymentNo, orderId, userId, amount, channel);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paymentNo", paymentNo);
        result.put("amount", amount);
        if ("BALANCE".equals(channel)) {
            Map<String, Object> payment = db.row("SELECT * FROM payment WHERE id = ?", paymentId);
            Map<String, Object> wallet = walletService.lockWallet("USER", userId);
            BigDecimal balance = MoneyUtils.nz((BigDecimal) wallet.get("balance"));
            if (balance.compareTo(amount) < 0) {
                throw new BizException(ErrorCode.BALANCE_INSUFFICIENT);
            }
            BigDecimal newBalance = MoneyUtils.scale(balance.subtract(amount));
            db.update("UPDATE wallet SET balance = ?, updated_at = now() WHERE id = ?", newBalance, wallet.get("id"));
            walletService.addTransaction(((Number) wallet.get("id")).longValue(), "PAY", amount.negate(), newBalance,
                    "PAYMENT", paymentNo, "订单 " + orderNo + " 余额支付");
            int updated = db.update("UPDATE payment SET status = 'SUCCESS', paid_at = now(), updated_at = now() WHERE id = ? AND status = 'PENDING'", paymentId);
            if (updated == 0) {
                throw new BizException(ErrorCode.CONFLICT, "支付单状态异常");
            }
            payment.put("status", "SUCCESS");
            applyPaymentSuccess(payment);
            result.put("status", "SUCCESS");
            result.put("orderStatus", "PAID");
        } else {
            int timeoutMinutes = config.getInt("order_timeout_minutes", 30);
            OffsetDateTime createdAt = (OffsetDateTime) order.get("createdAt");
            result.put("expireAt", createdAt.plusMinutes(timeoutMinutes));
            result.put("status", "PENDING");
            result.put("orderStatus", "PENDING_PAY");
        }
        return result;
    }

    // ============ 模拟网关下单 ============

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> simTrade(Long userId, String bizType, String bizNo, String result) {
        if (!"PAYMENT".equals(bizType) && !"RECHARGE".equals(bizType)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "bizType 必须为 PAYMENT 或 RECHARGE");
        }
        if (!"SUCCESS".equals(result) && !"FAIL".equals(result)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "result 必须为 SUCCESS 或 FAIL");
        }
        String channel;
        BigDecimal amount;
        if ("PAYMENT".equals(bizType)) {
            Map<String, Object> lookup = db.row("SELECT id, order_id, user_id FROM payment WHERE payment_no = ?", bizNo);
            if (lookup == null || ((Number) lookup.get("userId")).longValue() != userId) {
                throw new BizException(ErrorCode.NOT_FOUND, "支付单不存在");
            }
            db.row("SELECT id FROM trade_order WHERE id = ? FOR UPDATE", ((Number) lookup.get("orderId")).longValue());
            Map<String, Object> payment = db.row("SELECT * FROM payment WHERE payment_no = ? FOR UPDATE", bizNo);
            if ("BALANCE".equals(payment.get("channel"))) {
                throw new BizException(ErrorCode.PAYMENT_CHANNEL_INVALID, "余额支付无需模拟渠道");
            }
            Map<String, Object> existing = db.row(
                    "SELECT * FROM sim_channel_trade WHERE channel = ? AND biz_type = 'PAYMENT' AND out_trade_no = ?",
                    payment.get("channel"), bizNo);
            if (existing != null) {
                return existing;
            }
            if (!"PENDING".equals(payment.get("status"))) {
                throw new BizException(ErrorCode.ORDER_STATUS_INVALID, "支付单状态不可支付");
            }
            channel = (String) payment.get("channel");
            amount = MoneyUtils.scale((BigDecimal) payment.get("amount"));
        } else {
            Map<String, Object> lookup = db.row("SELECT id, user_id FROM recharge WHERE recharge_no = ?", bizNo);
            if (lookup == null || ((Number) lookup.get("userId")).longValue() != userId) {
                throw new BizException(ErrorCode.NOT_FOUND, "充值单不存在");
            }
            Map<String, Object> recharge = db.row("SELECT * FROM recharge WHERE recharge_no = ? FOR UPDATE", bizNo);
            Map<String, Object> existing = db.row(
                    "SELECT * FROM sim_channel_trade WHERE channel = ? AND biz_type = 'RECHARGE' AND out_trade_no = ?",
                    recharge.get("channel"), bizNo);
            if (existing != null) {
                return existing;
            }
            if (!"PENDING".equals(recharge.get("status"))) {
                throw new BizException(ErrorCode.ORDER_STATUS_INVALID, "充值单状态不可支付");
            }
            channel = (String) recharge.get("channel");
            amount = MoneyUtils.scale((BigDecimal) recharge.get("amount"));
        }
        return simChannelService.accept(channel, bizType, bizNo, amount, result);
    }

    // ============ 回调处理 ============

    @Transactional(rollbackFor = Exception.class)
    public void handleCallback(String bizType, String outTradeNo, String channelTradeNo, String channel,
                               BigDecimal amount, String status) {
        if ("PAYMENT".equals(bizType)) {
            if ("FAILED".equals(status)) {
                db.update("UPDATE payment SET status = 'FAILED', updated_at = now() WHERE payment_no = ? AND status = 'PENDING'", outTradeNo);
                return;
            }
            if (!"SUCCESS".equals(status)) {
                return;
            }
            Map<String, Object> lookup = db.row("SELECT order_id FROM payment WHERE payment_no = ?", outTradeNo);
            if (lookup == null) {
                return;
            }
            // 统一加锁顺序：先订单后支付单（与发起支付/取消/发货一致）
            db.row("SELECT id FROM trade_order WHERE id = ? FOR UPDATE", ((Number) lookup.get("orderId")).longValue());
            Map<String, Object> payment = db.row("SELECT * FROM payment WHERE payment_no = ? FOR UPDATE", outTradeNo);
            if (payment == null) {
                return;
            }
            String current = (String) payment.get("status");
            if ("SUCCESS".equals(current) || "FAILED".equals(current)) {
                return;
            }
            boolean wasPending = "PENDING".equals(current);
            int updated = db.update(
                    "UPDATE payment SET status = 'SUCCESS', channel_trade_no = ?, paid_at = now(), updated_at = now() "
                            + "WHERE payment_no = ? AND status IN ('PENDING','CLOSED') AND amount = ?",
                    channelTradeNo, outTradeNo, amount);
            if (updated == 0) {
                return;
            }
            payment.put("channelTradeNo", channelTradeNo);
            if (wasPending) {
                applyPaymentSuccess(payment);
            } else {
                refund(payment, MoneyUtils.scale((BigDecimal) payment.get("amount")), "CANCEL_COMPENSATE", null, null,
                        "支付单已关闭，晚到支付自动退款");
            }
        } else if ("RECHARGE".equals(bizType)) {
            if ("FAILED".equals(status)) {
                db.update("UPDATE recharge SET status = 'FAILED', updated_at = now() WHERE recharge_no = ? AND status = 'PENDING'", outTradeNo);
                return;
            }
            if (!"SUCCESS".equals(status)) {
                return;
            }
            Map<String, Object> recharge = db.row("SELECT * FROM recharge WHERE recharge_no = ? FOR UPDATE", outTradeNo);
            if (recharge == null || !"PENDING".equals(recharge.get("status"))) {
                return;
            }
            int updated = db.update(
                    "UPDATE recharge SET status = 'SUCCESS', channel_trade_no = ?, paid_at = now(), updated_at = now() "
                            + "WHERE recharge_no = ? AND status = 'PENDING'", channelTradeNo, outTradeNo);
            if (updated == 0) {
                return;
            }
            BigDecimal amt = MoneyUtils.scale((BigDecimal) recharge.get("amount"));
            long userId = ((Number) recharge.get("userId")).longValue();
            Map<String, Object> wallet = walletService.lockWallet("USER", userId);
            BigDecimal newBalance = MoneyUtils.scale(MoneyUtils.nz((BigDecimal) wallet.get("balance")).add(amt));
            db.update("UPDATE wallet SET balance = ?, updated_at = now() WHERE id = ?", newBalance, wallet.get("id"));
            walletService.addTransaction(((Number) wallet.get("id")).longValue(), "RECHARGE", amt, newBalance,
                    "RECHARGE", outTradeNo, "余额充值");
        }
    }

    private void applyPaymentSuccess(Map<String, Object> payment) {
        long orderId = ((Number) payment.get("orderId")).longValue();
        BigDecimal amount = MoneyUtils.scale((BigDecimal) payment.get("amount"));
        int updated = db.update(
                "UPDATE trade_order SET status = 'PAID', paid_amount = pay_amount, pay_time = now(), version = version + 1, updated_at = now() "
                        + "WHERE id = ? AND status = 'PENDING_PAY'", orderId);
        if (updated == 0) {
            // 订单已取消或已被其他支付单支付 → 自动补偿退款入钱包
            refund(payment, amount, "CANCEL_COMPENSATE", null, null, "订单状态不可支付，自动补偿退款");
            return;
        }
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE id = ?", orderId);
        Object userCouponId = order.get("userCouponId");
        if (userCouponId != null) {
            long ucId = ((Number) userCouponId).longValue();
            int couponUpdated = db.update("UPDATE user_coupon SET status = 'USED', used_at = now(), updated_at = now() WHERE id = ? AND status = 'LOCKED'", ucId);
            if (couponUpdated > 0) {
                Map<String, Object> uc = db.row("SELECT coupon_id FROM user_coupon WHERE id = ?", ucId);
                db.update("UPDATE coupon SET used_count = used_count + 1, updated_at = now() WHERE id = ?", uc.get("couponId"));
            }
        }
        List<Map<String, Object>> items = db.rows("SELECT id, spu_id, quantity FROM trade_order_item WHERE order_id = ?", orderId);
        for (Map<String, Object> item : items) {
            db.update("UPDATE spu SET sales_count = sales_count + ?, updated_at = now() WHERE id = ?",
                    item.get("quantity"), item.get("spuId"));
        }
        db.insert("INSERT INTO trade_order_log (order_id, from_status, to_status, operator_type, operator_id, remark) "
                + "VALUES (?, 'PENDING_PAY', 'PAID', 'SYSTEM', NULL, '支付成功')", orderId);
    }

    // ============ 退款（由售后 / 补偿调用，处于调用方事务内） ============

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> refund(Map<String, Object> payment, BigDecimal amount, String type,
                                      Long orderItemId, Long afterSaleId, String reason) {
        BigDecimal amt = MoneyUtils.scale(amount);
        long paymentId = ((Number) payment.get("id")).longValue();
        Map<String, Object> lockedPayment = db.row("SELECT * FROM payment WHERE id = ? FOR UPDATE", paymentId);
        if (lockedPayment == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "支付单不存在");
        }
        long orderId = ((Number) lockedPayment.get("orderId")).longValue();
        long userId = ((Number) lockedPayment.get("userId")).longValue();
        String paymentNo = (String) lockedPayment.get("paymentNo");
        BigDecimal paymentAmount = MoneyUtils.scale((BigDecimal) lockedPayment.get("amount"));
        BigDecimal alreadyRefunded = MoneyUtils.nz((BigDecimal) lockedPayment.get("refundedAmount"));
        if (amt.compareTo(BigDecimal.ZERO) <= 0 || alreadyRefunded.add(amt).compareTo(paymentAmount) > 0) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "退款金额超过支付金额");
        }
        Long merchantId = null;
        if ("AFTER_SALE".equals(type)) {
            Map<String, Object> order = db.row("SELECT merchant_id FROM trade_order WHERE id = ?", orderId);
            merchantId = order == null ? null : ((Number) order.get("merchantId")).longValue();
        }
        String refundNo = noGen.generate("RFD");
        long refundId = db.insert(
                "INSERT INTO refund (refund_no, payment_id, order_id, order_item_id, after_sale_id, user_id, merchant_id, amount, type, reason) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                refundNo, paymentId, orderId, orderItemId, afterSaleId, userId, merchantId, amt, type, reason);
        Map<String, Object> wallet = walletService.lockWallet("USER", userId);
        BigDecimal newBalance = MoneyUtils.scale(MoneyUtils.nz((BigDecimal) wallet.get("balance")).add(amt));
        db.update("UPDATE wallet SET balance = ?, updated_at = now() WHERE id = ?", newBalance, wallet.get("id"));
        walletService.addTransaction(((Number) wallet.get("id")).longValue(), "REFUND", amt, newBalance,
                "REFUND", refundNo, "退款入账（原支付单 " + paymentNo + "）");
        db.update("UPDATE payment SET refunded_amount = refunded_amount + ?, updated_at = now() WHERE id = ?", amt, paymentId);
        return db.row("SELECT * FROM refund WHERE id = ?", refundId);
    }
}
