package com.shopplatform.merchant;

import com.shopplatform.auth.AuthService;
import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/merchant/staff")
public class MerchantStaffController {

    private static final Set<String> ERP_ROLES = Set.of("WAREHOUSE", "PURCHASER", "FINANCE");

    private final Db db;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;

    public MerchantStaffController(Db db, PasswordEncoder passwordEncoder, AuthService authService) {
        this.db = db;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
    }

    public record CreateStaffReq(@NotBlank String loginName, @NotBlank String password, String nickname,
                                 @NotBlank String dept, @NotBlank String staffRole) {
    }

    public record StatusReq(@NotBlank String status) {
    }

    public record PasswordReq(@NotBlank String newPassword) {
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT", "OWNER");
        return ApiResponse.ok(db.rows(
                "SELECT ms.id, ms.merchant_id, ms.account_id, ms.dept, ms.staff_role, ms.status, ms.created_at, "
                        + "a.login_name, a.nickname, a.status AS account_status "
                        + "FROM merchant_staff ms JOIN account a ON a.id = ms.account_id WHERE ms.merchant_id = ? ORDER BY ms.id", merchantId));
    }

    @PostMapping
    @Audit(module = "staff", action = "create")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody CreateStaffReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT", "OWNER");
        validateDeptRole(req.dept(), req.staffRole());
        if ("OWNER".equals(req.staffRole())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "不能通过员工接口创建店主账号");
        }
        if (db.count("SELECT count(*) FROM account WHERE login_name = ?", req.loginName().trim()) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "登录名已存在");
        }
        authService.validatePassword(req.password());
        String nickname = req.nickname() != null && !req.nickname().isBlank() ? req.nickname().trim() : req.loginName().trim();
        long accountId = db.insert("INSERT INTO account (login_name, password_hash, nickname, status) VALUES (?, ?, ?, 'ACTIVE')",
                req.loginName().trim(), passwordEncoder.encode(req.password()), nickname);
        long id = db.insert("INSERT INTO merchant_staff (merchant_id, account_id, dept, staff_role, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                merchantId, accountId, req.dept(), req.staffRole());
        return ApiResponse.ok(db.row(
                "SELECT ms.id, ms.merchant_id, ms.account_id, ms.dept, ms.staff_role, ms.status, a.login_name, a.nickname "
                        + "FROM merchant_staff ms JOIN account a ON a.id = ms.account_id WHERE ms.id = ?", id));
    }

    @PutMapping("/{id}")
    @Audit(module = "staff", action = "update-status")
    public ApiResponse<Map<String, Object>> updateStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT", "OWNER");
        if (!"ACTIVE".equals(req.status()) && !"DISABLED".equals(req.status())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "状态无效");
        }
        Map<String, Object> staff = requireStaff(merchantId, id);
        if ("OWNER".equals(staff.get("staffRole")) && "DISABLED".equals(req.status())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "不能禁用店主账号");
        }
        db.update("UPDATE merchant_staff SET status = ?, updated_at = now() WHERE id = ?", req.status(), id);
        if ("DISABLED".equals(req.status())) {
            authService.revokeSessions(((Number) staff.get("accountId")).longValue());
        }
        return ApiResponse.ok(db.row(
                "SELECT ms.id, ms.merchant_id, ms.account_id, ms.dept, ms.staff_role, ms.status, a.login_name, a.nickname "
                        + "FROM merchant_staff ms JOIN account a ON a.id = ms.account_id WHERE ms.id = ?", id));
    }

    @PutMapping("/{id}/password")
    @Audit(module = "staff", action = "reset-password")
    public ApiResponse<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody PasswordReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT", "OWNER");
        Map<String, Object> staff = requireStaff(merchantId, id);
        authService.validatePassword(req.newPassword());
        db.update("UPDATE account SET password_hash = ?, updated_at = now() WHERE id = ?",
                passwordEncoder.encode(req.newPassword()), staff.get("accountId"));
        authService.revokeSessions(((Number) staff.get("accountId")).longValue());
        return ApiResponse.ok();
    }

    private Map<String, Object> requireStaff(long merchantId, long id) {
        Map<String, Object> staff = db.row("SELECT id, account_id, staff_role, dept FROM merchant_staff WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (staff == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "员工不存在");
        }
        return staff;
    }

    private static void validateDeptRole(String dept, String role) {
        boolean ok = ("MERCHANT".equals(dept) && ("OPERATOR".equals(role) || "OWNER".equals(role)))
                || ("ERP".equals(dept) && ERP_ROLES.contains(role));
        if (!ok) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "部门与角色组合无效");
        }
    }
}
