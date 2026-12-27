package com.shopplatform.payment;

import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.common.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class ReconciliationService {

    private final Db db;

    public ReconciliationService(Db db) {
        this.db = db;
    }

    private static final class Run {
        final long batchId;
        int count;
        int mismatch;

        Run(long batchId) {
            this.batchId = batchId;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> runForDate(LocalDate date) {
        db.update("DELETE FROM reconciliation_batch WHERE biz_date = ?", date);
        long batchId = db.insert("INSERT INTO reconciliation_batch (biz_date, status, item_count, mismatch_count) VALUES (?, 'MATCH', 0, 0)", date);
        Run run = new Run(batchId);
        checkPaymentVsChannel(run);
        checkRechargeVsChannel(run);
        checkOrderVsPayment(run);
        checkRefundVsPayment(run);
        checkWalletBalance(run);
        checkSettlement(run);
        checkStock(run);
        String status = run.mismatch > 0 ? "MISMATCH" : "MATCH";
        db.update("UPDATE reconciliation_batch SET status = ?, item_count = ?, mismatch_count = ? WHERE id = ?",
                status, run.count, run.mismatch, batchId);
        return detail(batchId);
    }

    private void addItem(Run run, String type, String refKey, String expected, String actual, boolean ok, String message) {
        run.count++;
        if (!ok) {
            run.mismatch++;
        }
        db.insert("INSERT INTO reconciliation_item (batch_id, check_type, ref_key, expected, actual, status, message) VALUES (?, ?, ?, ?, ?, ?, ?)",
                run.batchId, type, truncate(refKey, 128), truncate(expected, 255), truncate(actual, 255),
                ok ? "MATCH" : "MISMATCH", ok ? null : truncate(message, 500));
    }

    private void checkPaymentVsChannel(Run run) {
        List<Map<String, Object>> payments = db.rows("SELECT * FROM payment WHERE channel <> 'BALANCE' AND status = 'SUCCESS' ORDER BY id");
        for (Map<String, Object> p : payments) {
            String paymentNo = String.valueOf(p.get("paymentNo"));
            List<Map<String, Object>> trades = db.rows(
                    "SELECT * FROM sim_channel_trade WHERE biz_type = 'PAYMENT' AND out_trade_no = ?", paymentNo);
            boolean ok = trades.size() == 1;
            Map<String, Object> trade = trades.isEmpty() ? null : trades.get(0);
            if (ok) {
                ok = "SUCCESS".equals(trade.get("status"))
                        && Objects.equals(trade.get("channel"), p.get("channel"))
                        && MoneyUtils.scale((BigDecimal) trade.get("amount")).compareTo(MoneyUtils.scale((BigDecimal) p.get("amount"))) == 0
                        && p.get("channelTradeNo") != null
                        && Objects.equals(trade.get("channelTradeNo"), p.get("channelTradeNo"));
            }
            addItem(run, "PAYMENT_VS_CHANNEL", paymentNo, "payment SUCCESS 对应唯一成功渠道交易",
                    trade == null ? "无渠道交易" : trade.get("status") + "/" + trade.get("channelTradeNo"),
                    ok, "支付单与模拟渠道交易不一致");
        }
        List<Map<String, Object>> trades = db.rows("SELECT * FROM sim_channel_trade WHERE biz_type = 'PAYMENT' AND status = 'SUCCESS' ORDER BY id");
        for (Map<String, Object> t : trades) {
            String outNo = String.valueOf(t.get("outTradeNo"));
            Map<String, Object> p = db.row("SELECT * FROM payment WHERE payment_no = ?", outNo);
            boolean ok = p != null && "SUCCESS".equals(p.get("status"))
                    && Objects.equals(t.get("channelTradeNo"), p.get("channelTradeNo"))
                    && MoneyUtils.scale((BigDecimal) t.get("amount")).compareTo(MoneyUtils.scale((BigDecimal) p.get("amount"))) == 0
                    && Objects.equals(t.get("channel"), p.get("channel"));
            addItem(run, "PAYMENT_VS_CHANNEL", outNo, "渠道交易对应成功支付单",
                    p == null ? "无支付单" : p.get("status") + "/" + p.get("channelTradeNo"),
                    ok, "渠道交易缺少匹配的成功支付单");
        }
    }

    private void checkRechargeVsChannel(Run run) {
        List<Map<String, Object>> recharges = db.rows("SELECT * FROM recharge WHERE status = 'SUCCESS' ORDER BY id");
        for (Map<String, Object> r : recharges) {
            String rechargeNo = String.valueOf(r.get("rechargeNo"));
            List<Map<String, Object>> trades = db.rows(
                    "SELECT * FROM sim_channel_trade WHERE biz_type = 'RECHARGE' AND out_trade_no = ?", rechargeNo);
            boolean ok = trades.size() == 1;
            Map<String, Object> trade = trades.isEmpty() ? null : trades.get(0);
            if (ok) {
                ok = "SUCCESS".equals(trade.get("status"))
                        && Objects.equals(trade.get("channel"), r.get("channel"))
                        && MoneyUtils.scale((BigDecimal) trade.get("amount")).compareTo(MoneyUtils.scale((BigDecimal) r.get("amount"))) == 0
                        && r.get("channelTradeNo") != null
                        && Objects.equals(trade.get("channelTradeNo"), r.get("channelTradeNo"));
            }
            addItem(run, "RECHARGE_VS_CHANNEL", rechargeNo, "充值 SUCCESS 对应唯一成功渠道交易",
                    trade == null ? "无渠道交易" : trade.get("status") + "/" + trade.get("channelTradeNo"),
                    ok, "充值单与模拟渠道交易不一致");
        }
        List<Map<String, Object>> trades = db.rows("SELECT * FROM sim_channel_trade WHERE biz_type = 'RECHARGE' AND status = 'SUCCESS' ORDER BY id");
        for (Map<String, Object> t : trades) {
            String outNo = String.valueOf(t.get("outTradeNo"));
            Map<String, Object> r = db.row("SELECT * FROM recharge WHERE recharge_no = ?", outNo);
            boolean ok = r != null && "SUCCESS".equals(r.get("status"))
                    && Objects.equals(t.get("channelTradeNo"), r.get("channelTradeNo"))
                    && MoneyUtils.scale((BigDecimal) t.get("amount")).compareTo(MoneyUtils.scale((BigDecimal) r.get("amount"))) == 0
                    && Objects.equals(t.get("channel"), r.get("channel"));
            addItem(run, "RECHARGE_VS_CHANNEL", outNo, "渠道交易对应成功充值单",
                    r == null ? "无充值单" : r.get("status") + "/" + r.get("channelTradeNo"),
                    ok, "渠道交易缺少匹配的成功充值单");
        }
    }

    private void checkOrderVsPayment(Run run) {
        List<Map<String, Object>> orders = db.rows("SELECT * FROM trade_order ORDER BY id");
        for (Map<String, Object> o : orders) {
            String status = String.valueOf(o.get("status"));
            List<Map<String, Object>> pays = db.rows("SELECT * FROM payment WHERE order_id = ? AND status = 'SUCCESS' ORDER BY id", o.get("id"));
            String orderNo = String.valueOf(o.get("orderNo"));
            if ("PAID".equals(status) || "SHIPPED".equals(status) || "COMPLETED".equals(status) || "REFUNDED".equals(status)) {
                List<Map<String, Object>> active = pays.stream()
                        .filter(p -> MoneyUtils.scale((BigDecimal) p.get("refundedAmount")).compareTo(MoneyUtils.scale((BigDecimal) p.get("amount"))) < 0)
                        .toList();
                boolean ok = active.size() == 1;
                StringBuilder msg = new StringBuilder();
                if (ok) {
                    Map<String, Object> p = active.get(0);
                    ok = checkOrderPaymentPair(o, p, msg);
                } else if (active.isEmpty() && pays.size() == 1) {
                    // 整单售后退款：订单状态不变，唯一支付单已全额退款且退款类型为 AFTER_SALE
                    Map<String, Object> p = pays.get(0);
                    BigDecimal paid = MoneyUtils.scale((BigDecimal) o.get("paidAmount"));
                    BigDecimal pay = MoneyUtils.scale((BigDecimal) o.get("payAmount"));
                    BigDecimal refundAmount = MoneyUtils.scale((BigDecimal) o.get("refundAmount"));
                    BigDecimal pamt = MoneyUtils.scale((BigDecimal) p.get("amount"));
                    BigDecimal pRefunded = MoneyUtils.scale((BigDecimal) p.get("refundedAmount"));
                    BigDecimal afterSaleRefundSum = dec(db.row(
                            "SELECT COALESCE(sum(amount), 0) AS s FROM refund WHERE payment_id = ? AND type = 'AFTER_SALE'",
                            p.get("id")).get("s"));
                    boolean fullAfterSale = paid.compareTo(pay) == 0 && pamt.compareTo(pay) == 0
                            && pRefunded.compareTo(pamt) == 0 && refundAmount.compareTo(pay) == 0
                            && afterSaleRefundSum.compareTo(pamt) == 0;
                    if (fullAfterSale) {
                        ok = checkOrderPaymentPair(o, p, msg);
                    } else {
                        ok = false;
                        msg.append("无有效支付单且非整单售后退款;");
                    }
                } else {
                    msg.append("有效支付单数量=").append(active.size());
                }
                for (Map<String, Object> other : pays) {
                    if (active.contains(other)) {
                        continue;
                    }
                    if (active.isEmpty() && pays.size() == 1) {
                        // 整单售后退款场景：唯一支付单已由 AFTER_SALE 全额退款，无需 CANCEL_COMPENSATE
                        continue;
                    }
                    if (MoneyUtils.scale((BigDecimal) other.get("refundedAmount")).compareTo(MoneyUtils.scale((BigDecimal) other.get("amount"))) != 0
                            || db.count("SELECT count(*) FROM refund WHERE payment_id = ? AND type = 'CANCEL_COMPENSATE' AND amount = ?",
                            other.get("id"), MoneyUtils.scale((BigDecimal) other.get("amount"))) == 0) {
                        ok = false;
                        msg.append("多支付未补偿:").append(other.get("paymentNo")).append(";");
                    }
                }
                addItem(run, "ORDER_VS_PAYMENT", orderNo, "1 个有效支付单", "pays=" + pays.size() + ",active=" + active.size(), ok,
                        ok ? null : msg.toString());
            } else if ("CANCELLED".equals(status) && !pays.isEmpty()) {
                boolean ok = true;
                StringBuilder msg = new StringBuilder();
                for (Map<String, Object> p : pays) {
                    if (MoneyUtils.scale((BigDecimal) p.get("refundedAmount")).compareTo(MoneyUtils.scale((BigDecimal) p.get("amount"))) != 0
                            || db.count("SELECT count(*) FROM refund WHERE payment_id = ? AND type = 'CANCEL_COMPENSATE' AND amount = ?",
                            p.get("id"), MoneyUtils.scale((BigDecimal) p.get("amount"))) == 0) {
                        ok = false;
                        msg.append("取消订单支付未补偿:").append(p.get("paymentNo")).append(";");
                    }
                }
                addItem(run, "ORDER_VS_PAYMENT", orderNo, "已取消订单支付全部补偿退款", "pays=" + pays.size(), ok, ok ? null : msg.toString());
            }
        }
    }

    private boolean checkOrderPaymentPair(Map<String, Object> o, Map<String, Object> p, StringBuilder msg) {
        boolean ok = true;
        BigDecimal paid = MoneyUtils.scale((BigDecimal) o.get("paidAmount"));
        BigDecimal pay = MoneyUtils.scale((BigDecimal) o.get("payAmount"));
        BigDecimal pamt = MoneyUtils.scale((BigDecimal) p.get("amount"));
        if (paid.compareTo(pay) != 0 || pamt.compareTo(pay) != 0) {
            ok = false;
            msg.append("金额不一致;");
        }
        if (!Objects.equals(num(o.get("userId")), num(p.get("userId")))) {
            ok = false;
            msg.append("用户不一致;");
        }
        if (!"BALANCE".equals(p.get("channel"))) {
            Map<String, Object> t = db.row("SELECT * FROM sim_channel_trade WHERE biz_type = 'PAYMENT' AND out_trade_no = ?", p.get("paymentNo"));
            if (t == null || !Objects.equals(t.get("channelTradeNo"), p.get("channelTradeNo"))) {
                ok = false;
                msg.append("渠道交易号不一致;");
            }
        }
        return ok;
    }

    private void checkRefundVsPayment(Run run) {
        List<Map<String, Object>> payments = db.rows("SELECT * FROM payment ORDER BY id");
        for (Map<String, Object> p : payments) {
            BigDecimal sum = MoneyUtils.scale((BigDecimal) db.row("SELECT COALESCE(sum(amount), 0) AS s FROM refund WHERE payment_id = ?", p.get("id")).get("s"));
            BigDecimal refunded = MoneyUtils.scale((BigDecimal) p.get("refundedAmount"));
            BigDecimal amount = MoneyUtils.scale((BigDecimal) p.get("amount"));
            boolean ok = sum.compareTo(refunded) == 0 && refunded.compareTo(amount) <= 0;
            addItem(run, "REFUND_VS_PAYMENT", String.valueOf(p.get("paymentNo")), "refunded=" + refunded, "sum=" + sum, ok,
                    ok ? null : "退款金额与支付单不一致");
        }
        List<Map<String, Object>> refunds = db.rows("SELECT * FROM refund WHERE type = 'AFTER_SALE' ORDER BY id");
        for (Map<String, Object> r : refunds) {
            Map<String, Object> afterSale = db.row("SELECT * FROM after_sale WHERE id = ?", r.get("afterSaleId"));
            boolean ok = afterSale != null
                    && MoneyUtils.scale((BigDecimal) afterSale.get("refundAmount")).compareTo(MoneyUtils.scale((BigDecimal) r.get("amount"))) == 0
                    && "REFUNDED".equals(afterSale.get("status"));
            addItem(run, "REFUND_VS_PAYMENT", String.valueOf(r.get("refundNo")), "after_sale REFUNDED 且金额一致",
                    afterSale == null ? "无售后单" : afterSale.get("status") + "/" + MoneyUtils.scale((BigDecimal) afterSale.get("refundAmount")),
                    ok, "售后退款与售后单不一致");
        }
    }

    private void checkWalletBalance(Run run) {
        List<Map<String, Object>> wallets = db.rows("SELECT * FROM wallet ORDER BY id");
        for (Map<String, Object> w : wallets) {
            BigDecimal sum = MoneyUtils.scale((BigDecimal) db.row("SELECT COALESCE(sum(amount), 0) AS s FROM wallet_transaction WHERE wallet_id = ?", w.get("id")).get("s"));
            BigDecimal balance = MoneyUtils.scale((BigDecimal) w.get("balance"));
            boolean ok = sum.compareTo(balance) == 0;
            String msg = ok ? null : "余额与流水合计不一致";
            if ("MERCHANT".equals(w.get("ownerType"))) {
                BigDecimal applying = MoneyUtils.scale((BigDecimal) db.row(
                        "SELECT COALESCE(sum(amount), 0) AS s FROM withdrawal WHERE merchant_id = ? AND status = 'APPLYING'", w.get("ownerId")).get("s"));
                if (applying.compareTo(MoneyUtils.scale((BigDecimal) w.get("frozen"))) != 0) {
                    ok = false;
                    msg = "冻结金额与审核中提现合计不一致";
                }
            } else if (MoneyUtils.scale((BigDecimal) w.get("frozen")).compareTo(BigDecimal.ZERO) != 0) {
                ok = false;
                msg = "用户冻结金额应为 0";
            }
            addItem(run, "WALLET_BALANCE", w.get("ownerType") + ":" + w.get("ownerId"), "balance=" + balance, "sum=" + sum, ok, msg);
        }
    }

    private void checkSettlement(Run run) {
        List<Map<String, Object>> settlements = db.rows("SELECT * FROM settlement ORDER BY id");
        Set<Long> merchantIds = new HashSet<>();
        for (Map<String, Object> s : settlements) {
            BigDecimal net = MoneyUtils.scale((BigDecimal) s.get("netAmount"));
            BigDecimal gross = MoneyUtils.scale((BigDecimal) s.get("grossAmount"));
            BigDecimal commission = MoneyUtils.scale((BigDecimal) s.get("commissionAmount"));
            BigDecimal refund = MoneyUtils.scale((BigDecimal) s.get("refundAmount"));
            BigDecimal calc = MoneyUtils.scale(gross.subtract(commission).subtract(refund));
            boolean ok1 = net.compareTo(calc) == 0;
            addItem(run, "SETTLEMENT", String.valueOf(s.get("settleNo")), "net=" + net, "calc=" + calc, ok1,
                    ok1 ? null : "结算净额公式不一致");
            BigDecimal ledgerSum = MoneyUtils.scale((BigDecimal) db.row(
                    "SELECT COALESCE(sum(amount), 0) AS s FROM merchant_ledger WHERE settlement_id = ?", s.get("id")).get("s"));
            boolean ok2 = ledgerSum.compareTo(net) == 0;
            addItem(run, "SETTLEMENT", String.valueOf(s.get("settleNo")), "ledgerSum=" + net, "sum=" + ledgerSum, ok2,
                    ok2 ? null : "结算单绑定账本合计不一致");
            merchantIds.add(((Number) s.get("merchantId")).longValue());
        }
        for (Long merchantId : merchantIds) {
            BigDecimal paidSum = MoneyUtils.scale((BigDecimal) db.row(
                    "SELECT COALESCE(sum(net_amount), 0) AS s FROM settlement WHERE merchant_id = ? AND status = 'PAID'", merchantId).get("s"));
            BigDecimal incomeSum = MoneyUtils.scale((BigDecimal) db.row(
                    "SELECT COALESCE(sum(wt.amount), 0) AS s FROM wallet_transaction wt JOIN wallet w ON w.id = wt.wallet_id "
                            + "WHERE w.owner_type = 'MERCHANT' AND w.owner_id = ? AND wt.type = 'INCOME'", merchantId).get("s"));
            boolean ok = paidSum.compareTo(incomeSum) == 0;
            addItem(run, "SETTLEMENT", "WALLET_INCOME:" + merchantId, "paidSum=" + paidSum, "incomeSum=" + incomeSum, ok,
                    ok ? null : "商家结算收入流水与已打款结算单不一致");
        }
    }

    private void checkStock(Run run) {
        List<Map<String, Object>> inventories = db.rows("SELECT * FROM inventory ORDER BY id");
        for (Map<String, Object> inv : inventories) {
            BigDecimal mvSum = dec(db.row(
                    "SELECT COALESCE(sum(quantity), 0) AS s FROM stock_movement WHERE warehouse_id = ? AND sku_id = ?",
                    inv.get("warehouseId"), inv.get("skuId")).get("s"));
            BigDecimal lockedSum = dec(db.row(
                    "SELECT COALESCE(sum(oi.quantity), 0) AS s FROM trade_order_item oi JOIN trade_order o ON o.id = oi.order_id "
                            + "WHERE (o.status = 'PENDING_PAY' OR (o.status = 'PAID' AND COALESCE(oi.refunded_amount, 0) < oi.pay_amount)) "
                            + "AND o.merchant_id = ? AND o.warehouse_id = ? AND oi.sku_id = ?",
                    inv.get("merchantId"), inv.get("warehouseId"), inv.get("skuId")).get("s"));
            int stock = ((Number) inv.get("stock")).intValue();
            int locked = ((Number) inv.get("lockedStock")).intValue();
            boolean ok = mvSum.compareTo(BigDecimal.valueOf(stock)) == 0
                    && lockedSum.compareTo(BigDecimal.valueOf(locked)) == 0
                    && stock >= locked && locked >= 0;
            addItem(run, "STOCK", "wh" + inv.get("warehouseId") + ":sku" + inv.get("skuId"),
                    "stock=" + stock + ",locked=" + locked, "mvSum=" + mvSum + ",lockedSum=" + lockedSum,
                    ok, "库存与流水或锁定量不一致");
        }
    }

    public PageResult<Map<String, Object>> batches(int page, int pageSize) {
        long total = db.count("SELECT count(*) FROM reconciliation_batch");
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows("SELECT * FROM reconciliation_batch ORDER BY biz_date DESC, id DESC LIMIT ? OFFSET ?",
                ps, (long) (p - 1) * ps);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> detail(Long batchId) {
        Map<String, Object> batch = db.row("SELECT * FROM reconciliation_batch WHERE id = ?", batchId);
        if (batch == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "对账批次不存在");
        }
        batch.put("items", db.rows("SELECT * FROM reconciliation_item WHERE batch_id = ? ORDER BY id", batchId));
        return batch;
    }

    private static BigDecimal dec(Object v) {
        if (v == null) {
            return MoneyUtils.ZERO;
        }
        if (v instanceof BigDecimal b) {
            return MoneyUtils.scale(b);
        }
        return MoneyUtils.scale(new BigDecimal(v.toString()));
    }

    private static Long num(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
