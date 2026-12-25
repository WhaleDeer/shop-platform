package com.shopplatform.payment;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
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
@RequestMapping("/api/user/wallet")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    public record RechargeReq(@NotNull BigDecimal amount, @NotBlank String channel) {
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> wallet() {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(walletService.userWallet(userId));
    }

    @GetMapping("/transactions")
    public ApiResponse<PageResult<Map<String, Object>>> transactions(@RequestParam(defaultValue = "1") int page,
                                                                     @RequestParam(defaultValue = "10") int pageSize) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(walletService.userTransactions(userId, page, pageSize));
    }

    @PostMapping("/recharges")
    @Audit(module = "wallet", action = "recharge")
    public ApiResponse<Map<String, Object>> createRecharge(@Valid @RequestBody RechargeReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(walletService.createRecharge(userId, req.amount(), req.channel()));
    }

    @GetMapping("/recharges/{rechargeNo}")
    public ApiResponse<Map<String, Object>> getRecharge(@PathVariable String rechargeNo) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(walletService.getRecharge(userId, rechargeNo));
    }
}
