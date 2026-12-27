package com.shopplatform.admin;

import com.shopplatform.auth.AuthService;
import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import com.shopplatform.security.AuthPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final Db db;
    private final AuthService authService;

    public AdminUserController(Db db, AuthService authService) {
        this.db = db;
        this.authService = authService;
    }

    public record StatusReq(@NotBlank String status) {
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String keyword,
                                                             @RequestParam(required = false) String status,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        StringBuilder where = new StringBuilder(" FROM account a WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (a.login_name ILIKE ? OR a.nickname ILIKE ? OR a.phone ILIKE ?) ");
            String kw = "%" + keyword.trim() + "%";
            params.add(kw);
            params.add(kw);
            params.add(kw);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND a.status = ? ");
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
                "SELECT a.id, a.login_name, a.phone, a.nickname, a.avatar_url, a.admin_level, a.status, a.created_at, "
                        + "(SELECT m.shop_name FROM merchant_staff ms JOIN merchant m ON m.id = ms.merchant_id WHERE ms.account_id = a.id LIMIT 1) AS shop_name "
                        + where + " ORDER BY a.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        Map<String, Object> account = db.row("SELECT id, login_name, phone, nickname, avatar_url, admin_level, status, created_at FROM account WHERE id = ?", id);
        if (account == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        account.put("staff", db.row("SELECT ms.id, ms.merchant_id, m.shop_name, ms.dept, ms.staff_role, ms.status "
                + "FROM merchant_staff ms JOIN merchant m ON m.id = ms.merchant_id WHERE ms.account_id = ?", id));
        account.put("wallet", db.row("SELECT id, balance, frozen FROM wallet WHERE owner_type = 'USER' AND owner_id = ?", id));
        return ApiResponse.ok(account);
    }

    @PostMapping("/{id}/status")
    @Audit(module = "user", action = "update-status")
    public ApiResponse<Map<String, Object>> updateStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        AuthPrincipal admin = AuthContext.requireAdmin(false);
        if (!"ACTIVE".equals(req.status()) && !"DISABLED".equals(req.status())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "状态无效");
        }
        if (id.equals(admin.accountId()) && "DISABLED".equals(req.status())) {
            throw new BizException(ErrorCode.CONFLICT, "不能禁用当前登录账号");
        }
        Map<String, Object> account = db.row("SELECT id, admin_level FROM account WHERE id = ?", id);
        if (account == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if ("SUPER".equals(account.get("adminLevel")) && !admin.isSuperAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN, "不能修改超级管理员状态");
        }
        db.update("UPDATE account SET status = ?, updated_at = now() WHERE id = ?", req.status(), id);
        if ("DISABLED".equals(req.status())) {
            authService.revokeSessions(id);
        }
        return ApiResponse.ok(db.row("SELECT id, login_name, phone, nickname, admin_level, status FROM account WHERE id = ?", id));
    }
}
