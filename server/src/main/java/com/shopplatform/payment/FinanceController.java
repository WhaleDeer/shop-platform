package com.shopplatform.payment;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.Db;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/finance")
public class FinanceController {

    private final Db db;
    private final SettlementService settlementService;
    private final WithdrawalService withdrawalService;
    private final ReconciliationService reconciliationService;
    private final WalletService walletService;

    public FinanceController(Db db, SettlementService settlementService, WithdrawalService withdrawalService,
                             ReconciliationService reconciliationService, WalletService walletService) {
        this.db = db;
        this.settlementService = settlementService;
        this.withdrawalService = withdrawalService;
        this.reconciliationService = reconciliationService;
        this.walletService = walletService;
    }

    public record WithdrawReq(@NotNull @DecimalMin("1.00") BigDecimal amount, @NotBlank String bankName,
                              @NotBlank String accountName, @NotBlank String accountNo) {
    }

    @GetMapping("/settlements")
    public ApiResponse<PageResult<Map<String, Object>>> settlements(@RequestParam(defaultValue = "1") int page,
                                                                    @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireFinance();
        return ApiResponse.ok(settlementService.merchantList(merchantId, page, pageSize));
    }

    @GetMapping("/settlements/{id}")
    public ApiResponse<Map<String, Object>> settlementDetail(@PathVariable Long id) {
        Long merchantId = AuthContext.requireFinance();
        return ApiResponse.ok(settlementService.merchantDetail(merchantId, id));
    }

    @GetMapping("/wallet")
    public ApiResponse<Map<String, Object>> wallet() {
        Long merchantId = AuthContext.requireFinance();
        Map<String, Object> wallet = walletService.getOrCreate("MERCHANT", merchantId);
        return ApiResponse.ok(db.row("SELECT id, owner_type, owner_id, balance, frozen FROM wallet WHERE id = ?", wallet.get("id")));
    }

    @GetMapping("/wallet/transactions")
    public ApiResponse<PageResult<Map<String, Object>>> walletTransactions(@RequestParam(defaultValue = "1") int page,
                                                                           @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireFinance();
        Map<String, Object> wallet = walletService.getOrCreate("MERCHANT", merchantId);
        long total = db.count("SELECT count(*) FROM wallet_transaction WHERE wallet_id = ?", wallet.get("id"));
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        return ApiResponse.ok(PageResult.of(
                db.rows("SELECT * FROM wallet_transaction WHERE wallet_id = ? ORDER BY id DESC LIMIT ? OFFSET ?",
                        wallet.get("id"), ps, (long) (p - 1) * ps),
                total, p, ps));
    }

    @GetMapping("/ledgers")
    public ApiResponse<PageResult<Map<String, Object>>> ledgers(@RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireFinance();
        long total = db.count("SELECT count(*) FROM merchant_ledger WHERE merchant_id = ?", merchantId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        return ApiResponse.ok(PageResult.of(
                db.rows("SELECT * FROM merchant_ledger WHERE merchant_id = ? ORDER BY id DESC LIMIT ? OFFSET ?",
                        merchantId, ps, (long) (p - 1) * ps),
                total, p, ps));
    }

    @GetMapping("/withdrawals")
    public ApiResponse<PageResult<Map<String, Object>>> withdrawals(@RequestParam(defaultValue = "1") int page,
                                                                    @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireFinance();
        return ApiResponse.ok(withdrawalService.merchantList(merchantId, page, pageSize));
    }

    @PostMapping("/withdrawals")
    @Audit(module = "withdrawal", action = "apply")
    public ApiResponse<Map<String, Object>> applyWithdrawal(@Valid @RequestBody WithdrawReq req) {
        Long merchantId = AuthContext.requireFinance();
        return ApiResponse.ok(withdrawalService.apply(merchantId, req.amount(), req.bankName(), req.accountName(), req.accountNo()));
    }

    @GetMapping("/reconciliation/batches")
    public ApiResponse<PageResult<Map<String, Object>>> reconciliationBatches(@RequestParam(defaultValue = "1") int page,
                                                                              @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireFinance();
        return ApiResponse.ok(reconciliationService.batches(page, pageSize));
    }

    @GetMapping("/reconciliation/batches/{id}")
    public ApiResponse<Map<String, Object>> reconciliationDetail(@PathVariable Long id) {
        AuthContext.requireFinance();
        return ApiResponse.ok(reconciliationService.detail(id));
    }
}
