package com.shopplatform.payment;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.job.JobLock;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/finance")
public class AdminFinanceController {

    private final SettlementService settlementService;
    private final WithdrawalService withdrawalService;
    private final ReconciliationService reconciliationService;
    private final JobLock jobLock;
    private final Db db;

    public AdminFinanceController(SettlementService settlementService, WithdrawalService withdrawalService,
                                  ReconciliationService reconciliationService, JobLock jobLock, Db db) {
        this.settlementService = settlementService;
        this.withdrawalService = withdrawalService;
        this.reconciliationService = reconciliationService;
        this.jobLock = jobLock;
        this.db = db;
    }

    public record RejectReq(@NotBlank String reason) {
    }

    public record RunReconciliationReq(LocalDate date) {
    }

    @GetMapping("/settlements")
    public ApiResponse<PageResult<Map<String, Object>>> settlements(@RequestParam(defaultValue = "1") int page,
                                                                    @RequestParam(defaultValue = "10") int pageSize,
                                                                    @RequestParam(required = false) Long merchantId) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(settlementService.adminList(merchantId, page, pageSize));
    }

    @GetMapping("/settlements/{id}")
    public ApiResponse<Map<String, Object>> settlementDetail(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(settlementService.adminDetail(id));
    }

    @PostMapping("/settlements/run")
    @Audit(module = "settlement", action = "run")
    public ApiResponse<Map<String, Object>> runSettlements(@RequestParam(required = false) LocalDate date) {
        AuthContext.requireAdmin(false);
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        LocalDate target = date == null ? today.minusDays(1) : date;
        if (!target.isBefore(today)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "只能补跑已经结束的自然日（不能是今天或未来日期）");
        }
        String lockToken = jobLock.tryLock("job:settlement", 300);
        if (lockToken == null) {
            throw new BizException(ErrorCode.CONFLICT, "结算任务正在执行，请稍后再试");
        }
        try {
            return ApiResponse.ok(settlementService.runForDate(target));
        } finally {
            jobLock.unlock("job:settlement", lockToken);
        }
    }

    @PostMapping("/settlements/{id}/confirm")
    @Audit(module = "settlement", action = "confirm")
    public ApiResponse<Map<String, Object>> confirm(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(settlementService.confirm(id));
    }

    @PostMapping("/settlements/{id}/pay")
    @Audit(module = "settlement", action = "pay")
    public ApiResponse<Map<String, Object>> pay(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(settlementService.pay(id));
    }

    @GetMapping("/withdrawals")
    public ApiResponse<PageResult<Map<String, Object>>> withdrawals(@RequestParam(required = false) String status,
                                                                    @RequestParam(defaultValue = "1") int page,
                                                                    @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(withdrawalService.adminList(status, page, pageSize));
    }

    @PostMapping("/withdrawals/{id}/approve")
    @Audit(module = "withdrawal", action = "approve")
    public ApiResponse<Map<String, Object>> approveWithdrawal(@PathVariable Long id) {
        Long adminId = AuthContext.requireAdmin(false).accountId();
        return ApiResponse.ok(withdrawalService.approve(id, adminId));
    }

    @PostMapping("/withdrawals/{id}/reject")
    @Audit(module = "withdrawal", action = "reject")
    public ApiResponse<Map<String, Object>> rejectWithdrawal(@PathVariable Long id, @Valid @RequestBody RejectReq req) {
        Long adminId = AuthContext.requireAdmin(false).accountId();
        return ApiResponse.ok(withdrawalService.reject(id, adminId, req.reason()));
    }

    @GetMapping("/sim-trades")
    public ApiResponse<PageResult<Map<String, Object>>> simTrades(@RequestParam(defaultValue = "1") int page,
                                                                  @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(db.page(
                "SELECT count(*) FROM sim_channel_trade",
                "SELECT t.*, n.status AS notify_status, n.attempts AS notify_attempts, n.last_error AS notify_last_error "
                        + "FROM sim_channel_trade t LEFT JOIN sim_channel_notify n ON n.trade_id = t.id ORDER BY t.id DESC",
                page, pageSize));
    }

    @GetMapping("/reconciliation/batches")
    public ApiResponse<PageResult<Map<String, Object>>> batches(@RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(reconciliationService.batches(page, pageSize));
    }

    @PostMapping("/reconciliation/run")
    @Audit(module = "reconciliation", action = "run")
    public ApiResponse<Map<String, Object>> runReconciliation(@RequestBody(required = false) RunReconciliationReq req) {
        AuthContext.requireAdmin(false);
        LocalDate date = req == null || req.date() == null ? LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")) : req.date();
        String lockToken = jobLock.tryLock("job:reconciliation", 300);
        if (lockToken == null) {
            throw new BizException(ErrorCode.CONFLICT, "对账任务正在执行，请稍后再试");
        }
        try {
            return ApiResponse.ok(reconciliationService.runForDate(date));
        } finally {
            jobLock.unlock("job:reconciliation", lockToken);
        }
    }

    @GetMapping("/reconciliation/batches/{id}")
    public ApiResponse<Map<String, Object>> batchDetail(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(reconciliationService.detail(id));
    }
}
