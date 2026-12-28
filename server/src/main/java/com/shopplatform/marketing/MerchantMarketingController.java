package com.shopplatform.marketing;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/merchant")
public class MerchantMarketingController {

    private final Db db;

    public MerchantMarketingController(Db db) {
        this.db = db;
    }

    // 每人限领固定 1 张，不再接受 perUserLimit 配置（旧客户端多传的字段会被忽略）
    public record CouponReq(@NotBlank String name, @NotBlank String type, BigDecimal thresholdAmount,
                            BigDecimal discountAmount, BigDecimal discountRate, BigDecimal maxDiscountAmount,
                            @NotNull @Min(1) Integer totalCount,
                            @NotNull OffsetDateTime startTime, @NotNull OffsetDateTime endTime) {
    }

    public record PromotionReq(@NotBlank String name, @NotNull @DecimalMin("0") BigDecimal thresholdAmount,
                               @NotNull @DecimalMin("0.01") BigDecimal reduceAmount,
                               @NotNull OffsetDateTime startTime, @NotNull OffsetDateTime endTime) {
    }

    public record SeckillReq(@NotNull Long spuId, @NotNull Long skuId, @NotNull @DecimalMin("0.01") BigDecimal seckillPrice,
                             @NotNull @Min(1) Integer seckillStock, @NotNull @Min(1) Integer perUserLimit,
                             @NotNull OffsetDateTime startTime, @NotNull OffsetDateTime endTime) {
    }

    static void validateCoupon(CouponReq req) {
        if (!req.endTime().isAfter(req.startTime())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "结束时间必须晚于开始时间");
        }
        if (!req.endTime().isAfter(OffsetDateTime.now())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "结束时间必须晚于当前时间");
        }
        BigDecimal threshold = req.thresholdAmount() == null ? BigDecimal.ZERO : req.thresholdAmount();
        if (threshold.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "门槛金额不能为负");
        }
        if ("FIXED".equals(req.type())) {
            if (req.discountAmount() == null || req.discountAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "满减券面额必须大于 0");
            }
            if (threshold.compareTo(BigDecimal.ZERO) > 0 && req.discountAmount().compareTo(threshold) >= 0) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "满减券面额必须小于门槛金额");
            }
        } else if ("DISCOUNT".equals(req.type())) {
            if (req.discountRate() == null || req.discountRate().compareTo(BigDecimal.ZERO) <= 0
                    || req.discountRate().compareTo(BigDecimal.ONE) >= 0) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "折扣率必须在 0 与 1 之间");
            }
            if (req.maxDiscountAmount() != null && req.maxDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "最高优惠金额必须大于 0");
            }
        } else {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "优惠券类型无效");
        }
    }

    static long insertCoupon(Db db, Long merchantId, CouponReq req) {
        BigDecimal threshold = req.thresholdAmount() == null ? BigDecimal.ZERO : req.thresholdAmount();
        return db.insert("INSERT INTO coupon (merchant_id, name, type, threshold_amount, discount_amount, discount_rate, max_discount_amount, "
                        + "total_count, per_user_limit, start_time, end_time, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, 'ACTIVE')",
                merchantId, req.name().trim(), req.type(), threshold, req.discountAmount(),
                req.discountRate() == null ? null : req.discountRate().setScale(4, RoundingMode.HALF_UP),
                req.maxDiscountAmount(), req.totalCount(), req.startTime(), req.endTime());
    }

    // ============ 优惠券 ============
    @GetMapping("/coupons")
    public ApiResponse<List<Map<String, Object>>> coupons() {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        return ApiResponse.ok(db.rows("SELECT * FROM coupon WHERE merchant_id = ? ORDER BY id DESC", merchantId));
    }

    @PostMapping("/coupons")
    @Audit(module = "marketing", action = "create-coupon")
    public ApiResponse<Map<String, Object>> createCoupon(@Valid @RequestBody CouponReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        validateCoupon(req);
        long id = insertCoupon(db, merchantId, req);
        return ApiResponse.ok(db.row("SELECT * FROM coupon WHERE id = ?", id));
    }

    @PostMapping("/coupons/{id}/stop")
    @Audit(module = "marketing", action = "stop-coupon")
    public ApiResponse<Void> stopCoupon(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        int updated = db.update("UPDATE coupon SET status = 'STOPPED', updated_at = now() WHERE id = ? AND merchant_id = ? AND status = 'ACTIVE'", id, merchantId);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "优惠券不存在或已停止");
        }
        return ApiResponse.ok();
    }

    // ============ 满减 ============
    @GetMapping("/promotions")
    public ApiResponse<List<Map<String, Object>>> promotions() {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        return ApiResponse.ok(db.rows("SELECT * FROM promotion WHERE merchant_id = ? ORDER BY id DESC", merchantId));
    }

    @PostMapping("/promotions")
    @Audit(module = "marketing", action = "create-promotion")
    public ApiResponse<Map<String, Object>> createPromotion(@Valid @RequestBody PromotionReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        if (!req.endTime().isAfter(req.startTime())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "结束时间必须晚于开始时间");
        }
        if (req.thresholdAmount() != null && req.thresholdAmount().compareTo(BigDecimal.ZERO) > 0
                && req.reduceAmount().compareTo(req.thresholdAmount()) >= 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "满减金额必须小于门槛金额");
        }
        long id = db.insert("INSERT INTO promotion (merchant_id, name, threshold_amount, reduce_amount, start_time, end_time, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')",
                merchantId, req.name().trim(), req.thresholdAmount(), req.reduceAmount(), req.startTime(), req.endTime());
        return ApiResponse.ok(db.row("SELECT * FROM promotion WHERE id = ?", id));
    }

    @PostMapping("/promotions/{id}/stop")
    @Audit(module = "marketing", action = "stop-promotion")
    public ApiResponse<Void> stopPromotion(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        int updated = db.update("UPDATE promotion SET status = 'STOPPED', updated_at = now() WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "满减活动不存在");
        }
        return ApiResponse.ok();
    }

    // ============ 秒杀 ============
    @GetMapping("/seckills")
    public ApiResponse<List<Map<String, Object>>> seckills() {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        return ApiResponse.ok(db.rows(
                "SELECT a.*, s.name AS spu_name, k.name AS sku_name, k.price AS original_price "
                        + "FROM seckill_activity a JOIN spu s ON s.id = a.spu_id JOIN sku k ON k.id = a.sku_id "
                        + "WHERE a.merchant_id = ? ORDER BY a.id DESC", merchantId));
    }

    @PostMapping("/seckills")
    @Audit(module = "marketing", action = "create-seckill")
    public ApiResponse<Map<String, Object>> createSeckill(@Valid @RequestBody SeckillReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        Map<String, Object> merchant = db.row("SELECT status FROM merchant WHERE id = ?", merchantId);
        if (merchant == null || !"APPROVED".equals(merchant.get("status"))) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "商家当前状态不能创建秒杀活动");
        }
        Map<String, Object> sku = db.row("SELECT k.id, k.spu_id, k.price, k.status, s.status AS spu_status "
                + "FROM sku k JOIN spu s ON s.id = k.spu_id WHERE k.id = ? AND k.merchant_id = ?", req.skuId(), merchantId);
        if (sku == null || !((Number) sku.get("spuId")).equals(req.spuId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在或不属于本店商品");
        }
        if (!"ENABLE".equals(sku.get("status"))) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "SKU 已停用");
        }
        if (!"ON_SALE".equals(sku.get("spuStatus"))) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "仅在售商品可以创建秒杀活动");
        }
        BigDecimal original = (BigDecimal) sku.get("price");
        if (req.seckillPrice().compareTo(original) >= 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "秒杀价必须低于原价");
        }
        if (!req.endTime().isAfter(req.startTime())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "结束时间必须晚于开始时间");
        }
        if (!req.endTime().isAfter(OffsetDateTime.now())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "结束时间必须晚于当前时间");
        }
        Map<String, Object> warehouse = db.row("SELECT id FROM warehouse WHERE merchant_id = ? AND is_default = true LIMIT 1", merchantId);
        if (warehouse == null) {
            throw new BizException(ErrorCode.NO_DEFAULT_WAREHOUSE);
        }
        long available = db.count("SELECT coalesce(sum(stock - locked_stock), 0) FROM inventory WHERE warehouse_id = ? AND sku_id = ?",
                warehouse.get("id"), req.skuId());
        if (req.seckillStock() > available) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "秒杀库存不能超过默认仓可用库存");
        }
        long id = db.insert("INSERT INTO seckill_activity (merchant_id, spu_id, sku_id, seckill_price, seckill_stock, per_user_limit, start_time, end_time, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')",
                merchantId, req.spuId(), req.skuId(), req.seckillPrice(), req.seckillStock(), req.perUserLimit(), req.startTime(), req.endTime());
        return ApiResponse.ok(db.row("SELECT * FROM seckill_activity WHERE id = ?", id));
    }

    @PostMapping("/seckills/{id}/stop")
    @Audit(module = "marketing", action = "stop-seckill")
    public ApiResponse<Void> stopSeckill(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        int updated = db.update("UPDATE seckill_activity SET status = 'STOPPED', updated_at = now() WHERE id = ? AND merchant_id = ? AND status IN ('PENDING','APPROVED')",
                id, merchantId);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "秒杀活动不存在或已结束");
        }
        return ApiResponse.ok();
    }
}
