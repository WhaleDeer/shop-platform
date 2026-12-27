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
        return requireStaffInternal(false, dept, roles);
    }

    /**
     * 仅审核通过（APPROVED）的商家可执行经营管理类操作；冻结商家的读写由 requireStaff 管控、
     * 履约类接口（发货/售后/财务）继续可用。
     */
    public static Long requireActiveStaff(String dept, String... roles) {
        return requireStaffInternal(true, dept, roles);
    }

    private static Long requireStaffInternal(boolean requireApproved, String dept, String... roles) {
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
        String merchantStatus = p.merchantStatus();
        if (merchantStatus == null || "PENDING".equals(merchantStatus) || "REJECTED".equals(merchantStatus)) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "商家尚未通过审核或已被拒绝");
        }
        if (requireApproved && !"APPROVED".equals(merchantStatus)) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "商家当前状态无法执行该操作（店铺已冻结）");
        }
        return p.merchantId();
    }

    public static Long requireMerchantOwner() {
        return requireActiveStaff("MERCHANT", "OWNER");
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
        String merchantStatus = p.merchantStatus();
        if (merchantStatus == null || "PENDING".equals(merchantStatus) || "REJECTED".equals(merchantStatus)) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "商家尚未通过审核或已被拒绝");
        }
        return p.merchantId();
    }
}
