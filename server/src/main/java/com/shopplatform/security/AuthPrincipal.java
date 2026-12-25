package com.shopplatform.security;

public record AuthPrincipal(
        Long accountId,
        String loginName,
        String nickname,
        String adminLevel,
        Long merchantId,
        String merchantName,
        String merchantStatus,
        String openStatus,
        String dept,
        String staffRole,
        String staffStatus
) {
    public boolean isAdmin() {
        return adminLevel != null;
    }

    public boolean isSuperAdmin() {
        return "SUPER".equals(adminLevel);
    }

    public boolean isStaff() {
        return merchantId != null && "ACTIVE".equals(staffStatus);
    }
}
