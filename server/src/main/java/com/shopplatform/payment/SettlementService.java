package com.shopplatform.payment;

import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.common.OrderNoGenerator;
import com.shopplatform.common.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SettlementService {

    private final Db db;
    private final OrderNoGenerator noGen;
    private final WalletService walletService;

    public SettlementService(Db db, OrderNoGenerator noGen, WalletService walletService) {
        this.db = db;
        this.noGen = noGen;
        this.walletService = walletService;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> runForDate(LocalDate date) {
        String cutoff = date.plusDays(1).toString() + " 00:00:00+08";
        List<Map<String, Object>> merchants = db.rows("SELECT id FROM merchant ORDER BY id");
        List<Map<String, Object>> created = new ArrayList<>();
        for (Map<String, Object> m : merchants) {
            long merchantId = ((Number) m.get("id")).longValue();
            if (db.count("SELECT count(*) FROM settlement WHERE merchant_id = ? AND period_end = ?", merchantId, date) > 0) {
                continue;
            }
            // 锁定本次纳入结算的账本行，保证聚合与 settlement_id 绑定是同一批数据
            List<Map<String, Object>> ledgers = db.rows(
                    "SELECT id, type, amount FROM merchant_ledger WHERE merchant_id = ? AND settlement_id IS NULL "
                            + "AND created_at < ?::timestamptz ORDER BY id FOR UPDATE",
                    merchantId, cutoff);
            BigDecimal gross = MoneyUtils.ZERO;
            BigDecimal commission = MoneyUtils.ZERO;
            BigDecimal refund = MoneyUtils.ZERO;
            for (Map<String, Object> ledger : ledgers) {
                BigDecimal amount = MoneyUtils.scale((BigDecimal) ledger.get("amount"));
                String type = String.valueOf(ledger.get("type"));
                if ("SALE_INCOME".equals(type)) {
                    gross = MoneyUtils.scale(gross.add(amount));
                } else if ("COMMISSION".equals(type)) {
                    commission = MoneyUtils.scale(commission.subtract(amount));
                } else if ("REFUND_DEDUCT".equals(type)) {
                    refund = MoneyUtils.scale(refund.subtract(amount));
                }
            }
            BigDecimal net = MoneyUtils.scale(gross.subtract(commission).subtract(refund));
            if (net.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            String settleNo = noGen.generate("ST");
            long id = db.insert(
                    "INSERT INTO settlement (settle_no, merchant_id, period_end, gross_amount, commission_amount, refund_amount, net_amount, status) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING')",
                    settleNo, merchantId, date, gross, commission, refund, net);
            for (Map<String, Object> ledger : ledgers) {
                db.update("UPDATE merchant_ledger SET settlement_id = ? WHERE id = ?", id, ledger.get("id"));
            }
            created.add(db.row("SELECT * FROM settlement WHERE id = ?", id));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", date.toString());
        result.put("createdCount", created.size());
        result.put("created", created);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirm(Long id) {
        int updated = db.update("UPDATE settlement SET status = 'CONFIRMED', confirmed_at = now(), updated_at = now() WHERE id = ? AND status = 'PENDING'", id);
        if (updated == 0) {
            if (db.count("SELECT count(*) FROM settlement WHERE id = ?", id) == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "结算单不存在");
            }
            throw new BizException(ErrorCode.CONFLICT, "仅待确认结算单可以确认");
        }
        return db.row("SELECT * FROM settlement WHERE id = ?", id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> pay(Long id) {
        Map<String, Object> settlement = db.row("SELECT * FROM settlement WHERE id = ? FOR UPDATE", id);
        if (settlement == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "结算单不存在");
        }
        if (!"CONFIRMED".equals(settlement.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅已确认结算单可以打款");
        }
        long merchantId = ((Number) settlement.get("merchantId")).longValue();
        BigDecimal net = MoneyUtils.scale((BigDecimal) settlement.get("netAmount"));
        Map<String, Object> wallet = walletService.lockWallet("MERCHANT", merchantId);
        BigDecimal newBalance = MoneyUtils.scale(MoneyUtils.nz((BigDecimal) wallet.get("balance")).add(net));
        db.update("UPDATE wallet SET balance = ?, updated_at = now() WHERE id = ?", newBalance, wallet.get("id"));
        walletService.addTransaction(((Number) wallet.get("id")).longValue(), "INCOME", net, newBalance,
                "SETTLEMENT", String.valueOf(settlement.get("settleNo")), "结算单打款");
        db.update("UPDATE settlement SET status = 'PAID', paid_at = now(), updated_at = now() WHERE id = ?", id);
        return db.row("SELECT * FROM settlement WHERE id = ?", id);
    }

    public PageResult<Map<String, Object>> merchantList(Long merchantId, int page, int pageSize) {
        long total = db.count("SELECT count(*) FROM settlement WHERE merchant_id = ?", merchantId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows("SELECT * FROM settlement WHERE merchant_id = ? ORDER BY id DESC LIMIT ? OFFSET ?",
                merchantId, ps, (long) (p - 1) * ps);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> merchantDetail(Long merchantId, Long id) {
        Map<String, Object> settlement = db.row("SELECT * FROM settlement WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (settlement == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "结算单不存在");
        }
        settlement.put("ledgers", db.rows("SELECT * FROM merchant_ledger WHERE settlement_id = ? ORDER BY id", id));
        return settlement;
    }

    public PageResult<Map<String, Object>> adminList(Long merchantId, int page, int pageSize) {
        StringBuilder where = new StringBuilder(" FROM settlement s JOIN merchant m ON m.id = s.merchant_id WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
        if (merchantId != null) {
            where.append(" AND s.merchant_id = ? ");
            params.add(merchantId);
        }
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows(
                "SELECT s.*, m.shop_name " + where + " ORDER BY s.id DESC LIMIT ? OFFSET ?", full);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> adminDetail(Long id) {
        Map<String, Object> settlement = db.row("SELECT s.*, m.shop_name FROM settlement s JOIN merchant m ON m.id = s.merchant_id WHERE s.id = ?", id);
        if (settlement == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "结算单不存在");
        }
        settlement.put("ledgers", db.rows("SELECT * FROM merchant_ledger WHERE settlement_id = ? ORDER BY id", id));
        return settlement;
    }
}
