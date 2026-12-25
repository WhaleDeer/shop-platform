package com.shopplatform.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MoneyUtils {

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    public static final BigDecimal MIN_PAY = new BigDecimal("0.01");

    private MoneyUtils() {
    }

    public static BigDecimal scale(BigDecimal v) {
        if (v == null) {
            return ZERO;
        }
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal nz(BigDecimal v) {
        return v == null ? ZERO : v;
    }

    public static BigDecimal mul(BigDecimal a, int qty) {
        return scale(nz(a).multiply(BigDecimal.valueOf(qty)));
    }

    public static boolean positive(BigDecimal v) {
        return v != null && v.compareTo(BigDecimal.ZERO) > 0;
    }

    public static boolean gte(BigDecimal a, BigDecimal b) {
        return nz(a).compareTo(nz(b)) >= 0;
    }
}
