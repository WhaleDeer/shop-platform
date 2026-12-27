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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class WithdrawalService {

    private final Db db;
    private final OrderNoGenerator noGen;
    private final WalletService walletService;

    public WithdrawalService(Db db, OrderNoGenerator noGen, WalletService walletService) {
        this.db = db;
        this.noGen = noGen;
        this.walletService = walletService;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> apply(Long merchantId, BigDecimal amount, String bankName, String accountName, String accountNo) {
        if (amount == null || amount.compareTo(new BigDecimal("1.00")) < 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "提现金额不能低于 1.00 元");
        }
        if (bankName == null || bankName.isBlank() || accountName == null || accountName.isBlank()
                || accountNo == null || accountNo.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "请填写完整的银行名称、账户名和银行账号");
        }
        String account = accountNo.trim();
        if (!account.matches("^\\d{6,32}$")) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "银行账号应为 6-32 位数字");
        }
        BigDecimal amt = MoneyUtils.scale(amount);
        Map<String, Object> wallet = walletService.lockWallet("MERCHANT", merchantId);
        BigDecimal balance = MoneyUtils.nz((BigDecimal) wallet.get("balance"));
        if (balance.compareTo(amt) < 0) {
            throw new BizException(ErrorCode.WITHDRAW_BALANCE_INSUFFICIENT);
        }
        BigDecimal newBalance = MoneyUtils.scale(balance.subtract(amt));
        BigDecimal newFrozen = MoneyUtils.scale(MoneyUtils.nz((BigDecimal) wallet.get("frozen")).add(amt));
        db.update("UPDATE wallet SET balance = ?, frozen = ?, updated_at = now() WHERE id = ?", newBalance, newFrozen, wallet.get("id"));
        String withdrawNo = noGen.generate("WD");
        walletService.addTransaction(((Number) wallet.get("id")).longValue(), "WITHDRAW_FREEZE", amt.negate(), newBalance,
                "WITHDRAWAL", withdrawNo, "提现申请冻结");
        long id = db.insert("INSERT INTO withdrawal (withdraw_no, merchant_id, amount, bank_name, account_name, account_no, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'APPLYING')",
                withdrawNo, merchantId, amt, bankName.trim(), accountName.trim(), account);
        return db.row("SELECT * FROM withdrawal WHERE id = ?", id);
    }

    public PageResult<Map<String, Object>> merchantList(Long merchantId, int page, int pageSize) {
        long total = db.count("SELECT count(*) FROM withdrawal WHERE merchant_id = ?", merchantId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT id, withdraw_no, merchant_id, amount, bank_name, account_name, account_no, status, reject_reason, reviewed_at, paid_at, created_at "
                        + "FROM withdrawal WHERE merchant_id = ? ORDER BY id DESC LIMIT ? OFFSET ?", merchantId, ps, (long) (p - 1) * ps);
        return PageResult.of(list, total, p, ps);
    }

    public PageResult<Map<String, Object>> adminList(String status, int page, int pageSize) {
        StringBuilder where = new StringBuilder(" FROM withdrawal w JOIN merchant m ON m.id = w.merchant_id WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            where.append(" AND w.status = ? ");
            params.add(status);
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
                "SELECT w.id, w.withdraw_no, w.merchant_id, m.shop_name, w.amount, w.bank_name, w.account_name, "
                        + "CASE WHEN length(w.account_no) > 4 THEN repeat('*', length(w.account_no) - 4) || right(w.account_no, 4) ELSE w.account_no END AS account_no, "
                        + "w.status, w.reject_reason, w.reviewed_at, w.paid_at, w.created_at " + where + " ORDER BY w.id DESC LIMIT ? OFFSET ?", full);
        return PageResult.of(list, total, p, ps);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> approve(Long id, Long reviewerId) {
        Map<String, Object> withdrawal = db.row("SELECT * FROM withdrawal WHERE id = ? FOR UPDATE", id);
        if (withdrawal == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提现申请不存在");
        }
        if (!"APPLYING".equals(withdrawal.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅审核中的提现可以打款");
        }
        BigDecimal amount = MoneyUtils.scale((BigDecimal) withdrawal.get("amount"));
        long merchantId = ((Number) withdrawal.get("merchantId")).longValue();
        Map<String, Object> wallet = walletService.lockWallet("MERCHANT", merchantId);
        BigDecimal frozen = MoneyUtils.nz((BigDecimal) wallet.get("frozen"));
        BigDecimal newFrozen = MoneyUtils.scale(frozen.subtract(amount));
        db.update("UPDATE wallet SET frozen = ?, updated_at = now() WHERE id = ?", newFrozen, wallet.get("id"));
        db.update("UPDATE withdrawal SET status = 'PAID', reviewed_by = ?, reviewed_at = now(), paid_at = now(), updated_at = now() WHERE id = ?",
                reviewerId, id);
        return maskAccount(db.row("SELECT * FROM withdrawal WHERE id = ?", id));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reject(Long id, Long reviewerId, String reason) {
        Map<String, Object> withdrawal = db.row("SELECT * FROM withdrawal WHERE id = ? FOR UPDATE", id);
        if (withdrawal == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提现申请不存在");
        }
        if (!"APPLYING".equals(withdrawal.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅审核中的提现可以拒绝");
        }
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "拒绝原因不能为空");
        }
        BigDecimal amount = MoneyUtils.scale((BigDecimal) withdrawal.get("amount"));
        long merchantId = ((Number) withdrawal.get("merchantId")).longValue();
        Map<String, Object> wallet = walletService.lockWallet("MERCHANT", merchantId);
        BigDecimal balance = MoneyUtils.nz((BigDecimal) wallet.get("balance"));
        BigDecimal frozen = MoneyUtils.nz((BigDecimal) wallet.get("frozen"));
        BigDecimal newBalance = MoneyUtils.scale(balance.add(amount));
        BigDecimal newFrozen = MoneyUtils.scale(frozen.subtract(amount));
        db.update("UPDATE wallet SET balance = ?, frozen = ?, updated_at = now() WHERE id = ?", newBalance, newFrozen, wallet.get("id"));
        walletService.addTransaction(((Number) wallet.get("id")).longValue(), "WITHDRAW_REJECT", amount, newBalance,
                "WITHDRAWAL", String.valueOf(withdrawal.get("withdrawNo")), "提现被拒绝退回");
        db.update("UPDATE withdrawal SET status = 'REJECTED', reject_reason = ?, reviewed_by = ?, reviewed_at = now(), updated_at = now() WHERE id = ?",
                reason.trim(), reviewerId, id);
        return maskAccount(db.row("SELECT * FROM withdrawal WHERE id = ?", id));
    }

    private static Map<String, Object> maskAccount(Map<String, Object> row) {
        Object accountNo = row.get("accountNo");
        if (accountNo != null) {
            String no = String.valueOf(accountNo);
            String masked = no.length() > 4 ? "*".repeat(no.length() - 4) + no.substring(no.length() - 4) : no;
            row.put("accountNo", masked);
        }
        return row;
    }
}
