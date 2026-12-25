package com.shopplatform.payment;

import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.MoneyUtils;
import com.shopplatform.common.OrderNoGenerator;
import com.shopplatform.common.PageResult;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class WalletService {

    private final Db db;
    private final OrderNoGenerator noGen;

    public WalletService(Db db, OrderNoGenerator noGen) {
        this.db = db;
        this.noGen = noGen;
    }

    public Map<String, Object> getOrCreate(String ownerType, long ownerId) {
        Map<String, Object> wallet = db.row("SELECT * FROM wallet WHERE owner_type = ? AND owner_id = ?", ownerType, ownerId);
        if (wallet == null) {
            db.update("INSERT INTO wallet (owner_type, owner_id, balance, frozen) VALUES (?, ?, 0, 0) "
                    + "ON CONFLICT (owner_type, owner_id) DO NOTHING", ownerType, ownerId);
            wallet = db.row("SELECT * FROM wallet WHERE owner_type = ? AND owner_id = ?", ownerType, ownerId);
        }
        return wallet;
    }

    public Map<String, Object> lockWallet(String ownerType, long ownerId) {
        getOrCreate(ownerType, ownerId);
        return db.row("SELECT * FROM wallet WHERE owner_type = ? AND owner_id = ? FOR UPDATE", ownerType, ownerId);
    }

    public void addTransaction(long walletId, String type, BigDecimal amount, BigDecimal balanceAfter,
                               String refType, String refId, String remark) {
        db.insert("INSERT INTO wallet_transaction (txn_no, wallet_id, type, amount, balance_after, ref_type, ref_id, remark) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                noGen.generate("WT"), walletId, type, MoneyUtils.scale(amount), MoneyUtils.scale(balanceAfter),
                refType, refId, remark);
    }

    public Map<String, Object> userWallet(long userId) {
        Map<String, Object> wallet = getOrCreate("USER", userId);
        return db.row("SELECT id, owner_type, owner_id, balance, frozen FROM wallet WHERE id = ?", wallet.get("id"));
    }

    public PageResult<Map<String, Object>> userTransactions(long userId, int page, int pageSize) {
        Map<String, Object> wallet = getOrCreate("USER", userId);
        long total = db.count("SELECT count(*) FROM wallet_transaction WHERE wallet_id = ?", wallet.get("id"));
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT * FROM wallet_transaction WHERE wallet_id = ? ORDER BY id DESC LIMIT ? OFFSET ?",
                wallet.get("id"), ps, (long) (p - 1) * ps);
        return PageResult.of(list, total, p, ps);
    }

    public Map<String, Object> createRecharge(long userId, BigDecimal amount, String channel) {
        if (amount == null || amount.compareTo(new BigDecimal("0.01")) < 0 || amount.compareTo(new BigDecimal("50000")) > 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "充值金额需在 0.01 至 50000 之间");
        }
        if (!"SIM_ALIPAY".equals(channel) && !"SIM_WECHAT".equals(channel)) {
            throw new BizException(ErrorCode.PAYMENT_CHANNEL_INVALID, "充值渠道仅支持 SIM_ALIPAY / SIM_WECHAT");
        }
        String rechargeNo = noGen.generate("RC");
        long id = db.insert("INSERT INTO recharge (recharge_no, user_id, amount, channel, status) VALUES (?, ?, ?, ?, 'PENDING')",
                rechargeNo, userId, MoneyUtils.scale(amount), channel);
        return db.row("SELECT * FROM recharge WHERE id = ?", id);
    }

    public Map<String, Object> getRecharge(long userId, String rechargeNo) {
        Map<String, Object> recharge = db.row("SELECT * FROM recharge WHERE recharge_no = ? AND user_id = ?", rechargeNo, userId);
        if (recharge == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "充值单不存在");
        }
        return recharge;
    }
}
