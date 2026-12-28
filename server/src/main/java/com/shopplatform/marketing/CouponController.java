package com.shopplatform.marketing;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class CouponController {

    private final Db db;
    private final CouponService couponService;

    public CouponController(Db db, CouponService couponService) {
        this.db = db;
        this.couponService = couponService;
    }

    @GetMapping("/coupons/claimable")
    public ApiResponse<List<Map<String, Object>>> claimable() {
        // 未登录时传 -1，claimed_count 恒为 0；登录态由 JwtAuthFilter 填充
        var principal = AuthContext.current();
        long userId = principal == null ? -1L : principal.accountId();
        return ApiResponse.ok(db.rows(
                "SELECT c.id, c.merchant_id, c.name, c.type, c.threshold_amount, c.discount_amount, c.discount_rate, c.max_discount_amount, "
                        + "c.total_count, c.issued_count, 1 AS per_user_limit, c.start_time, c.end_time, m.shop_name, "
                        + "(c.total_count - c.issued_count) AS remaining, "
                        + "(SELECT count(*) FROM user_coupon uc WHERE uc.coupon_id = c.id AND uc.user_id = ?) AS claimed_count "
                        + "FROM coupon c LEFT JOIN merchant m ON m.id = c.merchant_id "
                        + "WHERE c.status = 'ACTIVE' AND now() BETWEEN c.start_time AND c.end_time AND c.issued_count < c.total_count "
                        + "ORDER BY c.id DESC", userId));
    }

    @PostMapping("/user/coupons/{couponId}/claim")
    @Audit(module = "coupon", action = "claim")
    public ApiResponse<Map<String, Object>> claim(@PathVariable Long couponId) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(couponService.claim(userId, couponId));
    }

    @GetMapping("/user/coupons/mine")
    public ApiResponse<PageResult<Map<String, Object>>> mine(@RequestParam(required = false) String status,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "20") int pageSize) {
        Long userId = AuthContext.requireLogin().accountId();
        StringBuilder where = new StringBuilder(" FROM user_coupon uc JOIN coupon c ON c.id = uc.coupon_id LEFT JOIN merchant m ON m.id = c.merchant_id WHERE uc.user_id = ? ");
        java.util.List<Object> params = new java.util.ArrayList<>();
        params.add(userId);
        if (status != null && !status.isBlank()) {
            where.append(" AND uc.status = ? ");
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
                "SELECT uc.id, uc.coupon_id, uc.status, uc.order_id, uc.received_at, uc.used_at, uc.expire_at, "
                        + "c.name, c.type, c.threshold_amount, c.discount_amount, c.discount_rate, c.max_discount_amount, c.merchant_id, c.status AS coupon_status, m.shop_name "
                        + where + " ORDER BY uc.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/seckills/active")
    public ApiResponse<List<Map<String, Object>>> activeSeckills() {
        return ApiResponse.ok(db.rows(
                "SELECT a.id, a.merchant_id, a.spu_id, a.sku_id, a.seckill_price, a.seckill_stock, a.sold_count, a.per_user_limit, "
                        + "a.start_time, a.end_time, s.name AS spu_name, s.subtitle, s.main_image, k.name AS sku_name, k.price AS original_price, m.shop_name, "
                        + "(a.sold_count >= a.seckill_stock) AS sold_out "
                        + "FROM seckill_activity a JOIN spu s ON s.id = a.spu_id JOIN sku k ON k.id = a.sku_id JOIN merchant m ON m.id = a.merchant_id "
                        + "JOIN category c ON c.id = s.category_id "
                        + "WHERE a.status = 'APPROVED' AND s.status = 'ON_SALE' AND k.status = 'ENABLE' AND m.status = 'APPROVED' AND m.open_status = 'OPEN' "
                        + "AND c.status = 'ENABLE' AND EXISTS (SELECT 1 FROM category pc WHERE pc.id = c.parent_id AND pc.status = 'ENABLE') "
                        + "AND now() BETWEEN a.start_time AND a.end_time ORDER BY a.end_time ASC"));
    }

    @GetMapping("/seckills/active/{id}")
    public ApiResponse<Map<String, Object>> activeSeckill(@PathVariable Long id) {
        Map<String, Object> row = db.row(
                "SELECT a.id, a.merchant_id, a.spu_id, a.sku_id, a.seckill_price, a.seckill_stock, a.sold_count, a.per_user_limit, "
                        + "a.start_time, a.end_time, s.name AS spu_name, s.main_image, k.name AS sku_name, k.price AS original_price, m.shop_name "
                        + "FROM seckill_activity a JOIN spu s ON s.id = a.spu_id JOIN sku k ON k.id = a.sku_id JOIN merchant m ON m.id = a.merchant_id "
                        + "JOIN category c ON c.id = s.category_id WHERE a.id = ? AND a.status = 'APPROVED' AND s.status = 'ON_SALE' "
                        + "AND k.status = 'ENABLE' AND m.status = 'APPROVED' AND m.open_status = 'OPEN' AND c.status = 'ENABLE' "
                        + "AND EXISTS (SELECT 1 FROM category pc WHERE pc.id = c.parent_id AND pc.status = 'ENABLE') "
                        + "AND now() BETWEEN a.start_time AND a.end_time", id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "秒杀活动不存在");
        }
        return ApiResponse.ok(row);
    }
}
