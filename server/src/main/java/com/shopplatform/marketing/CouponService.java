package com.shopplatform.marketing;

import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class CouponService {

    private final Db db;

    public CouponService(Db db) {
        this.db = db;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> claim(Long userId, Long couponId) {
        Map<String, Object> coupon = db.row("SELECT * FROM coupon WHERE id = ? FOR UPDATE", couponId);
        if (coupon == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "优惠券不存在");
        }
        if (!"ACTIVE".equals(coupon.get("status"))) {
            throw new BizException(ErrorCode.COUPON_INVALID, "优惠券已停止发放");
        }
        int timeCheck = db.count(
                "SELECT count(*) FROM coupon WHERE id = ? AND start_time <= now() AND end_time >= now()", couponId) > 0 ? 1 : 0;
        if (timeCheck == 0) {
            throw new BizException(ErrorCode.COUPON_INVALID, "优惠券不在领取时间内");
        }
        long issued = ((Number) coupon.get("issuedCount")).longValue();
        long total = ((Number) coupon.get("totalCount")).longValue();
        if (issued >= total) {
            throw new BizException(ErrorCode.COUPON_SOLD_OUT);
        }
        long mine = db.count("SELECT count(*) FROM user_coupon WHERE user_id = ? AND coupon_id = ?", userId, couponId);
        long limit = ((Number) coupon.get("perUserLimit")).longValue();
        if (mine >= limit) {
            throw new BizException(ErrorCode.COUPON_LIMIT);
        }
        db.update("UPDATE coupon SET issued_count = issued_count + 1, updated_at = now() WHERE id = ?", couponId);
        long id = db.insert("INSERT INTO user_coupon (user_id, coupon_id, status, expire_at) VALUES (?, ?, 'UNUSED', ?)",
                userId, couponId, coupon.get("endTime"));
        return db.row("SELECT * FROM user_coupon WHERE id = ?", id);
    }
}
