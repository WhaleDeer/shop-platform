package com.shopplatform.security;

import com.shopplatform.common.BizException;
import com.shopplatform.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;
import java.util.Set;

public final class AuthContext {

    private AuthContext() {
    }

    public static AuthPrincipal current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthPrincipal p) {
            return p;
        }
        return null;
    }

    public static AuthPrincipal requireLogin() {
        AuthPrincipal p = current();
        if (p == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return p;
    }

    public static AuthPrincipal requireAdmin(boolean superOnly) {
        AuthPrincipal p = requireLogin();
        if (!p.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN, "需要管理员权限");
        }
        if (superOnly && !p.isSuperAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN, "需要超级管理员权限");
        }
        return p;
    }

    public static Long requireStaff(String dept, String... roles) {
        AuthPrincipal p = requireLogin();
        if (p.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN, "管理员账号无商家端权限");
        }
        if (!p.isStaff()) {
            throw new BizException(ErrorCode.FORBIDDEN, "需要商家员工身份");
        }
        if (dept != null && !dept.equals(p.dept())) {
            throw new BizException(ErrorCode.FORBIDDEN, "需要 " + dept + " 部门权限");
        }
        if (roles != null && roles.length > 0) {
            Set<String> allowed = Set.copyOf(Arrays.asList(roles));
            if (!allowed.contains(p.staffRole())) {
                throw new BizException(ErrorCode.FORBIDDEN, "角色权限不足");
            }
        }
        return p.merchantId();
    }

    public static Long requireMerchantOwner() {
        return requireStaff("MERCHANT", "OWNER");
    }

    public static Long requireFinance() {
        AuthPrincipal p = requireLogin();
        if (p.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        if (!p.isStaff()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        boolean ok = ("MERCHANT".equals(p.dept()) && "OWNER".equals(p.staffRole()))
                || ("ERP".equals(p.dept()) && "FINANCE".equals(p.staffRole()));
        if (!ok) {
            throw new BizException(ErrorCode.FORBIDDEN, "需要财务权限");
        }
        return p.merchantId();
    }
}
