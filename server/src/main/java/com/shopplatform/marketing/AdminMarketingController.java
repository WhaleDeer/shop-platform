package com.shopplatform.marketing;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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
@RequestMapping("/api/admin")
public class AdminMarketingController {

    private final Db db;

    public AdminMarketingController(Db db) {
        this.db = db;
    }

    public record ReviewReq(@NotNull Boolean approve, String rejectReason) {
    }

    // ============ 平台券 ============
    @GetMapping("/coupons")
    public ApiResponse<PageResult<Map<String, Object>>> coupons(@RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(db.page(
                "SELECT count(*) FROM coupon WHERE merchant_id IS NULL",
                "SELECT * FROM coupon WHERE merchant_id IS NULL ORDER BY id DESC",
                page, pageSize));
    }

    @PostMapping("/coupons")
    @Audit(module = "marketing", action = "create-platform-coupon")
    public ApiResponse<Map<String, Object>> createCoupon(@Valid @RequestBody MerchantMarketingController.CouponReq req) {
        AuthContext.requireAdmin(false);
        MerchantMarketingController.validateCoupon(req);
        long id = MerchantMarketingController.insertCoupon(db, null, req);
        return ApiResponse.ok(db.row("SELECT * FROM coupon WHERE id = ?", id));
    }

    @PostMapping("/coupons/{id}/stop")
    @Audit(module = "marketing", action = "stop-platform-coupon")
    public ApiResponse<Void> stopCoupon(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        int updated = db.update("UPDATE coupon SET status = 'STOPPED', updated_at = now() WHERE id = ? AND merchant_id IS NULL AND status = 'ACTIVE'", id);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "平台优惠券不存在或已停止");
        }
        return ApiResponse.ok();
    }

    // ============ 秒杀审核 ============
    @GetMapping("/seckills")
    public ApiResponse<PageResult<Map<String, Object>>> seckills(@RequestParam(required = false) String status,
                                                                 @RequestParam(defaultValue = "1") int page,
                                                                 @RequestParam(defaultValue = "10") int pageSize) {
        AuthContext.requireAdmin(false);
        StringBuilder where = new StringBuilder(" FROM seckill_activity a JOIN spu s ON s.id = a.spu_id JOIN sku k ON k.id = a.sku_id JOIN merchant m ON m.id = a.merchant_id WHERE 1 = 1 ");
        List<Object> params = new ArrayList<>();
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
                "SELECT a.*, s.name AS spu_name, s.main_image, k.name AS sku_name, k.price AS original_price, m.shop_name "
                        + where + " ORDER BY a.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @PostMapping("/seckills/{id}/review")
    @Audit(module = "marketing", action = "review-seckill")
    public ApiResponse<Map<String, Object>> reviewSeckill(@PathVariable Long id, @Valid @RequestBody ReviewReq req) {
        AuthContext.requireAdmin(false);
        Map<String, Object> activity = db.row(
                "SELECT a.id, a.status, a.end_time, a.seckill_price, k.price AS sku_price, k.status AS sku_status, s.status AS spu_status, "
                        + "c.status AS category_status, pc.status AS parent_category_status "
                        + "FROM seckill_activity a JOIN sku k ON k.id = a.sku_id JOIN spu s ON s.id = a.spu_id "
                        + "JOIN category c ON c.id = s.category_id LEFT JOIN category pc ON pc.id = c.parent_id WHERE a.id = ?", id);
        if (activity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "秒杀活动不存在");
        }
        if (!"PENDING".equals(activity.get("status"))) {
            throw new BizException(ErrorCode.CONFLICT, "仅待审核活动可以审核");
        }
        if (Boolean.TRUE.equals(req.approve())) {
            if (!(activity.get("endTime") instanceof java.time.OffsetDateTime end) || !end.isAfter(java.time.OffsetDateTime.now())) {
                throw new BizException(ErrorCode.CONFLICT, "秒杀活动已结束，不能通过审核");
            }
            if (!"ON_SALE".equals(activity.get("spuStatus")) || !"ENABLE".equals(activity.get("skuStatus"))) {
                throw new BizException(ErrorCode.CONFLICT, "商品已下架或规格已停用，不能通过审核");
            }
            if (!"ENABLE".equals(activity.get("categoryStatus"))
                    || (activity.get("parentCategoryStatus") != null && !"ENABLE".equals(activity.get("parentCategoryStatus")))) {
                throw new BizException(ErrorCode.CONFLICT, "商品所属类目已停用，不能通过审核");
            }
            if (activity.get("skuPrice") != null && activity.get("seckillPrice") != null
                    && ((java.math.BigDecimal) activity.get("seckillPrice")).compareTo((java.math.BigDecimal) activity.get("skuPrice")) >= 0) {
                throw new BizException(ErrorCode.CONFLICT, "秒杀价不低于当前商品价，不能通过审核");
            }
            db.update("UPDATE seckill_activity SET status = 'APPROVED', reject_reason = NULL, updated_at = now() WHERE id = ?", id);
        } else {
            if (req.rejectReason() == null || req.rejectReason().isBlank()) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "拒绝原因不能为空");
            }
            db.update("UPDATE seckill_activity SET status = 'REJECTED', reject_reason = ?, updated_at = now() WHERE id = ?", req.rejectReason(), id);
        }
        return ApiResponse.ok(db.row("SELECT * FROM seckill_activity WHERE id = ?", id));
    }

    @PostMapping("/seckills/{id}/stop")
    @Audit(module = "marketing", action = "stop-seckill")
    public ApiResponse<Map<String, Object>> stopSeckill(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        int updated = db.update(
                "UPDATE seckill_activity SET status = 'STOPPED', updated_at = now() WHERE id = ? AND status IN ('PENDING','APPROVED')", id);
        if (updated == 0) {
            if (db.count("SELECT count(*) FROM seckill_activity WHERE id = ?", id) == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "秒杀活动不存在");
            }
            throw new BizException(ErrorCode.CONFLICT, "活动已停止或已结束");
        }
        return ApiResponse.ok(db.row("SELECT * FROM seckill_activity WHERE id = ?", id));
    }
}
