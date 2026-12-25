package com.shopplatform.trade;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class ReviewService {

    private final Db db;
    private final ObjectMapper objectMapper;

    public ReviewService(Db db, ObjectMapper objectMapper) {
        this.db = db;
        this.objectMapper = objectMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createReview(Long userId, String orderNo, Long itemId, int rating, String content,
                                            List<String> images, boolean anonymous) {
        Map<String, Object> order = db.row("SELECT * FROM trade_order WHERE order_no = ? AND user_id = ?", orderNo, userId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if (!"COMPLETED".equals(order.get("status"))) {
            throw new BizException(ErrorCode.ORDER_STATUS_INVALID, "订单完成后才能评价");
        }
        long orderId = ((Number) order.get("id")).longValue();
        Map<String, Object> item = db.row("SELECT * FROM trade_order_item WHERE id = ? AND order_id = ?", itemId, orderId);
        if (item == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单商品不存在");
        }
        if (Boolean.TRUE.equals(item.get("reviewed"))) {
            throw new BizException(ErrorCode.CONFLICT, "该商品已评价");
        }
        int updated = db.update("UPDATE trade_order_item SET reviewed = true WHERE id = ? AND reviewed = false", itemId);
        if (updated == 0) {
            throw new BizException(ErrorCode.CONFLICT, "该商品已评价");
        }
        String imagesJson;
        try {
            imagesJson = objectMapper.writeValueAsString(images == null ? List.of() : images);
        } catch (Exception e) {
            imagesJson = "[]";
        }
        long id = db.insert(
                "INSERT INTO product_review (order_item_id, order_id, spu_id, sku_id, user_id, merchant_id, rating, content, images, anonymous) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)",
                itemId, orderId, item.get("spuId"), item.get("skuId"), userId, item.get("merchantId"),
                rating, content, imagesJson, anonymous);
        return db.row("SELECT * FROM product_review WHERE id = ?", id);
    }

    public PageResult<Map<String, Object>> merchantReviews(Long merchantId, int page, int pageSize) {
        long total = db.count("SELECT count(*) FROM product_review WHERE merchant_id = ?", merchantId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT r.*, s.name AS spu_name, k.name AS sku_name, a.nickname AS user_nickname, a.avatar_url AS user_avatar "
                        + "FROM product_review r JOIN spu s ON s.id = r.spu_id JOIN sku k ON k.id = r.sku_id JOIN account a ON a.id = r.user_id "
                        + "WHERE r.merchant_id = ? ORDER BY r.created_at DESC LIMIT ? OFFSET ?", merchantId, ps, (long) (p - 1) * ps);
        return PageResult.of(list, total, p, ps);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reply(Long merchantId, Long reviewId, String content) {
        Map<String, Object> review = db.row("SELECT id FROM product_review WHERE id = ? AND merchant_id = ?", reviewId, merchantId);
        if (review == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "评价不存在");
        }
        if (content == null || content.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "回复内容不能为空");
        }
        db.update("UPDATE product_review SET reply_content = ?, reply_at = now(), updated_at = now() WHERE id = ?", content.trim(), reviewId);
        return db.row("SELECT * FROM product_review WHERE id = ?", reviewId);
    }
}
