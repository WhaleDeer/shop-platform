package com.shopplatform.catalog;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import com.shopplatform.security.AuthPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private static final String VISIBLE_JOIN = " FROM spu s JOIN merchant m ON m.id = s.merchant_id "
            + "JOIN category c ON c.id = s.category_id "
            + "WHERE s.status = 'ON_SALE' AND m.status = 'APPROVED' AND m.open_status = 'OPEN' "
            + "AND c.status = 'ENABLE' AND EXISTS (SELECT 1 FROM category pc WHERE pc.id = c.parent_id AND pc.status = 'ENABLE') "
            + "AND EXISTS (SELECT 1 FROM sku ek WHERE ek.spu_id = s.id AND ek.status = 'ENABLE') ";

    private final Db db;
    private final CategoryService categoryService;

    public CatalogController(Db db, CategoryService categoryService) {
        this.db = db;
        this.categoryService = categoryService;
    }

    @GetMapping("/categories")
    public ApiResponse<List<Map<String, Object>>> categories() {
        return ApiResponse.ok(categoryService.tree(true));
    }

    @GetMapping("/spus")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String keyword,
                                                             @RequestParam(required = false) Long categoryId,
                                                             @RequestParam(required = false) Long merchantId,
                                                             @RequestParam(required = false) BigDecimal minPrice,
                                                             @RequestParam(required = false) BigDecimal maxPrice,
                                                             @RequestParam(required = false) String sort,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "12") int pageSize) {
        StringBuilder where = new StringBuilder(VISIBLE_JOIN);
        List<Object> params = new ArrayList<>();
        if (merchantId != null) {
            where.append(" AND s.merchant_id = ? ");
            params.add(merchantId);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = "%" + keyword.trim().replace("%", "\\%").replace("_", "\\_") + "%";
            where.append(" AND (s.name ILIKE ? OR s.subtitle ILIKE ?) ");
            params.add(kw);
            params.add(kw);
        }
        if (categoryId != null) {
            Map<String, Object> cat = db.row(
                    "SELECT c.id, c.level, c.status, p.status AS parent_status FROM category c LEFT JOIN category p ON p.id = c.parent_id WHERE c.id = ?",
                    categoryId);
            if (cat == null || !"ENABLE".equals(cat.get("status"))
                    || (cat.get("parentStatus") != null && !"ENABLE".equals(cat.get("parentStatus")))) {
                return ApiResponse.ok(PageResult.of(List.of(), 0, page, pageSize));
            }
            if (((Number) cat.get("level")).intValue() == 1) {
                where.append(" AND (s.category_id = ? OR c.parent_id = ?) ");
                params.add(categoryId);
                params.add(categoryId);
            } else {
                where.append(" AND s.category_id = ? ");
                params.add(categoryId);
            }
        }
        if (minPrice != null) {
            where.append(" AND s.min_price >= ? ");
            params.add(minPrice);
        }
        if (maxPrice != null) {
            where.append(" AND s.min_price <= ? ");
            params.add(maxPrice);
        }
        String orderBy = switch (sort == null ? "" : sort) {
            case "sales" -> " ORDER BY s.sales_count DESC, s.id DESC ";
            case "price_asc" -> " ORDER BY s.min_price ASC, s.id DESC ";
            case "price_desc" -> " ORDER BY s.min_price DESC, s.id DESC ";
            default -> " ORDER BY s.created_at DESC, s.id DESC ";
        };
        Object[] arr = params.toArray();
        long total = db.count("SELECT count(*) " + where, arr);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        Object[] full = new Object[arr.length + 2];
        System.arraycopy(arr, 0, full, 0, arr.length);
        full[arr.length] = ps;
        full[arr.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = db.rows(
                "SELECT s.id, s.merchant_id, s.category_id, s.name, s.subtitle, s.main_image, s.min_price, s.max_price, s.sales_count, "
                        + "m.shop_name, c.name AS category_name, "
                        + "COALESCE((SELECT sum(i.stock - i.locked_stock) FROM sku k JOIN inventory i ON i.sku_id = k.id "
                        + "JOIN warehouse w ON w.id = i.warehouse_id WHERE k.spu_id = s.id AND k.status = 'ENABLE' "
                        + "AND w.merchant_id = s.merchant_id AND w.is_default = true), 0) AS available_stock "
                        + where + orderBy + " LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/shops/{id}")
    public ApiResponse<Map<String, Object>> shop(@PathVariable Long id) {
        Map<String, Object> shop = db.row(
                "SELECT id, shop_name, logo_url, description, notice FROM merchant "
                        + "WHERE id = ? AND status = 'APPROVED' AND open_status = 'OPEN'", id);
        if (shop == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "店铺不存在或已关闭");
        }
        return ApiResponse.ok(shop);
    }

    @GetMapping("/spus/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        Map<String, Object> spu = db.row(
                "SELECT s.id, s.merchant_id, s.category_id, s.name, s.subtitle, s.main_image, s.images, s.description, s.attrs, s.spec_def, "
                        + "s.status, s.sales_count, s.min_price, s.max_price, s.created_at, m.shop_name, m.logo_url, m.description AS shop_description, m.notice, "
                        + "c.name AS category_name "
                        + VISIBLE_JOIN + " AND s.id = ?", id);
        if (spu == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品不存在或已下架");
        }
        Map<String, Object> shop = new LinkedHashMap<>();
        shop.put("id", spu.remove("merchantId"));
        shop.put("shopName", spu.remove("shopName"));
        shop.put("logoUrl", spu.remove("logoUrl"));
        shop.put("description", spu.remove("shopDescription"));
        shop.put("notice", spu.remove("notice"));
        spu.put("shop", shop);

        List<Map<String, Object>> skus = db.rows(
                "SELECT k.id, k.spu_id, k.sku_code, k.name, k.specs, k.price, k.status, k.image_url, k.warn_stock, "
                        + "COALESCE((SELECT sum(i.stock - i.locked_stock) FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id "
                        + "WHERE i.sku_id = k.id AND w.merchant_id = k.merchant_id AND w.is_default = true), 0) AS available_stock "
                        + "FROM sku k WHERE k.spu_id = ? AND k.status = 'ENABLE' ORDER BY k.id", id);
        spu.put("skus", skus);

        Map<String, Object> seckill = db.row(
                "SELECT id, sku_id, seckill_price, seckill_stock, sold_count, per_user_limit, start_time, end_time, status "
                        + "FROM seckill_activity WHERE spu_id = ? AND status = 'APPROVED' AND now() BETWEEN start_time AND end_time "
                        + "AND EXISTS (SELECT 1 FROM sku ks WHERE ks.id = seckill_activity.sku_id AND ks.status = 'ENABLE') "
                        + "ORDER BY id DESC LIMIT 1", id);
        spu.put("seckill", seckill);

        Map<String, Object> review = db.row(
                "SELECT COALESCE(avg(rating), 0) AS avg_rating, count(*) AS count FROM product_review WHERE spu_id = ?", id);
        spu.put("reviewSummary", review);

        AuthPrincipal p = AuthContext.current();
        boolean favorite = false;
        if (p != null) {
            favorite = db.count("SELECT count(*) FROM user_favorite WHERE user_id = ? AND spu_id = ?", p.accountId(), id) > 0;
        }
        spu.put("favorite", favorite);
        return ApiResponse.ok(spu);
    }

    @GetMapping("/spus/{id}/reviews")
    public ApiResponse<PageResult<Map<String, Object>>> reviews(@PathVariable Long id,
                                                                @RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "10") int pageSize) {
        long total = db.count("SELECT count(*) FROM product_review WHERE spu_id = ?", id);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT r.id, r.order_item_id, r.rating, r.content, r.images, r.anonymous, r.reply_content, r.reply_at, r.created_at, "
                        + "CASE WHEN r.anonymous THEN '匿名用户' ELSE a.nickname END AS nickname, "
                        + "CASE WHEN r.anonymous THEN NULL ELSE a.avatar_url END AS avatar_url, oi.sku_name "
                        + "FROM product_review r JOIN account a ON a.id = r.user_id JOIN trade_order_item oi ON oi.id = r.order_item_id "
                        + "WHERE r.spu_id = ? ORDER BY r.created_at DESC LIMIT ? OFFSET ?", id, ps, (long) (p - 1) * ps);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }
}
