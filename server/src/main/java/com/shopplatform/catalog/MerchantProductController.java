package com.shopplatform.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/merchant")
public class MerchantProductController {

    private final Db db;
    private final CategoryService categoryService;
    private final ObjectMapper objectMapper;

    public MerchantProductController(Db db, CategoryService categoryService, ObjectMapper objectMapper) {
        this.db = db;
        this.categoryService = categoryService;
        this.objectMapper = objectMapper;
    }

    public record SkuReq(Long id, @NotBlank String skuCode, @NotBlank String name, Object specs,
                         @NotNull @DecimalMin("0.01") BigDecimal price, String imageUrl, Integer warnStock, String status) {
    }

    public record ProductReq(@NotNull Long categoryId, @NotBlank String name, String subtitle, String mainImage,
                             Object images, String description, Object attrs, Object specDef,
                             @Valid List<SkuReq> skus) {
    }

    public record SkuStatusReq(@NotBlank String status) {
    }

    private String json(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "JSON 字段格式错误");
        }
    }

    @GetMapping("/products")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String keyword,
                                                             @RequestParam(required = false) String status,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        StringBuilder where = new StringBuilder(" FROM spu s LEFT JOIN category c ON c.id = s.category_id WHERE s.merchant_id = ? ");
        StringBuilder args = new StringBuilder();
        Object[] baseArgs;
        java.util.List<Object> params = new java.util.ArrayList<>();
        params.add(merchantId);
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (s.name ILIKE ? OR s.subtitle ILIKE ?) ");
            params.add("%" + keyword.trim() + "%");
            params.add("%" + keyword.trim() + "%");
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND s.status = ? ");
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
                "SELECT s.id, s.merchant_id, s.category_id, s.name, s.subtitle, s.main_image, s.status, s.sales_count, s.min_price, s.max_price, s.created_at, "
                        + "c.name AS category_name, "
                        + "(SELECT count(*) FROM sku k WHERE k.spu_id = s.id) AS sku_count, "
                        + "(SELECT coalesce(sum(i.stock - i.locked_stock), 0) FROM sku k JOIN inventory i ON i.sku_id = k.id WHERE k.spu_id = s.id) AS total_stock, "
                        + "(SELECT coalesce(sum(i.stock - i.locked_stock), 0) FROM sku k JOIN inventory i ON i.sku_id = k.id "
                        + "JOIN warehouse w ON w.id = i.warehouse_id WHERE k.spu_id = s.id AND k.status = 'ENABLE' "
                        + "AND w.merchant_id = s.merchant_id AND w.is_default = true) AS default_stock "
                        + where + " ORDER BY s.id DESC LIMIT ? OFFSET ?", full);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @GetMapping("/products/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        Map<String, Object> spu = db.row("SELECT s.*, c.name AS category_name FROM spu s LEFT JOIN category c ON c.id = s.category_id WHERE s.id = ? AND s.merchant_id = ?", id, merchantId);
        if (spu == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品不存在");
        }
        spu.put("skus", db.rows(
                "SELECT k.*, (SELECT coalesce(sum(i.stock - i.locked_stock), 0) FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id "
                        + "WHERE i.sku_id = k.id AND w.merchant_id = k.merchant_id AND w.is_default = true) AS available_stock "
                        + "FROM sku k WHERE k.spu_id = ? ORDER BY k.id", id));
        return ApiResponse.ok(spu);
    }

    @PostMapping("/products")
    @Audit(module = "product", action = "create")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody ProductReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        categoryService.validateCategoryForProduct(req.categoryId());
        if (req.skus() == null || req.skus().isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "至少需要一个 SKU");
        }
        long spuId = db.insert(
                "INSERT INTO spu (merchant_id, category_id, name, subtitle, main_image, images, description, attrs, spec_def, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?::jsonb, ?::jsonb, 'DRAFT')",
                merchantId, req.categoryId(), req.name().trim(), req.subtitle(), req.mainImage(),
                req.images() == null ? "[]" : json(req.images()), req.description(),
                req.attrs() == null ? "{}" : json(req.attrs()), req.specDef() == null ? "[]" : json(req.specDef()));
        insertSkus(spuId, merchantId, req.skus());
        recalcPrice(spuId);
        return ApiResponse.ok(db.row("SELECT * FROM spu WHERE id = ?", spuId));
    }

    @PutMapping("/products/{id}")
    @Audit(module = "product", action = "update")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody ProductReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        Map<String, Object> spu = db.row("SELECT id FROM spu WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (spu == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品不存在");
        }
        categoryService.validateCategoryForProduct(req.categoryId());
        db.update("UPDATE spu SET category_id = ?, name = ?, subtitle = ?, main_image = ?, images = ?::jsonb, description = ?, attrs = ?::jsonb, spec_def = ?::jsonb, updated_at = now() WHERE id = ?",
                req.categoryId(), req.name().trim(), req.subtitle(), req.mainImage(),
                req.images() == null ? "[]" : json(req.images()), req.description(),
                req.attrs() == null ? "{}" : json(req.attrs()), req.specDef() == null ? "[]" : json(req.specDef()), id);
        List<String> disabledSkuCodes = new java.util.ArrayList<>();
        if (req.skus() != null) {
            if (req.skus().isEmpty()) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "至少保留一个 SKU");
            }
            java.util.Set<Long> keepIds = new java.util.HashSet<>();
            for (SkuReq s : req.skus()) {
                if (s.id() != null) {
                    keepIds.add(s.id());
                }
            }
            // 规格组变更后，不在本次提交里的旧 SKU 必须停用，否则仍会在前台可售
            List<Map<String, Object>> oldSkus = db.rows(
                    "SELECT id, sku_code, status FROM sku WHERE spu_id = ? AND merchant_id = ?", id, merchantId);
            for (Map<String, Object> old : oldSkus) {
                long oldId = ((Number) old.get("id")).longValue();
                if (keepIds.contains(oldId) || !"ENABLE".equals(old.get("status"))) {
                    continue;
                }
                Map<String, Object> inv = db.row(
                        "SELECT COALESCE(sum(stock), 0) AS stock, COALESCE(sum(locked_stock), 0) AS locked FROM inventory WHERE sku_id = ?",
                        oldId);
                long stock = ((Number) inv.get("stock")).longValue();
                long locked = ((Number) inv.get("locked")).longValue();
                if (stock > 0 || locked > 0) {
                    throw new BizException(ErrorCode.CONFLICT,
                            "规格「" + old.get("skuCode") + "」仍有库存（在库 " + stock + "，锁定 " + locked + "），请先在 ERP 调整或调拨库存后再移除该规格");
                }
                db.update("UPDATE sku SET status = 'DISABLE', updated_at = now() WHERE id = ?", oldId);
                db.update("UPDATE seckill_activity SET status = 'STOPPED', updated_at = now() WHERE sku_id = ? AND status IN ('PENDING','APPROVED')", oldId);
                disabledSkuCodes.add(String.valueOf(old.get("skuCode")));
            }
            for (SkuReq s : req.skus()) {
                if (s.id() != null) {
                    int updated = db.update("UPDATE sku SET sku_code = ?, name = ?, specs = ?::jsonb, price = ?, image_url = ?, warn_stock = ?, updated_at = now() "
                                    + "WHERE id = ? AND spu_id = ? AND merchant_id = ?",
                            s.skuCode().trim(), s.name().trim(), s.specs() == null ? "{}" : json(s.specs()), s.price(),
                            s.imageUrl(), s.warnStock() == null ? 0 : s.warnStock(), s.id(), id, merchantId);
                    if (updated == 0) {
                        throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在");
                    }
                }
            }
            for (SkuReq s : req.skus()) {
                if (s.id() == null) {
                    insertSkus(id, merchantId, List.of(s));
                }
            }
            recalcPrice(id);
        }
        Map<String, Object> result = db.row("SELECT * FROM spu WHERE id = ?", id);
        if (!disabledSkuCodes.isEmpty()) {
            result.put("disabledSkuCodes", disabledSkuCodes);
        }
        return ApiResponse.ok(result);
    }

    @PostMapping("/products/{id}/publish")
    @Audit(module = "product", action = "publish")
    public ApiResponse<Void> publish(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        Map<String, Object> spu = db.row("SELECT s.id, s.category_id, s.status, m.status AS merchant_status, c.level AS category_level, "
                + "c.status AS category_status, pc.status AS parent_category_status "
                + "FROM spu s JOIN merchant m ON m.id = s.merchant_id LEFT JOIN category c ON c.id = s.category_id "
                + "LEFT JOIN category pc ON pc.id = c.parent_id WHERE s.id = ? AND s.merchant_id = ?", id, merchantId);
        if (spu == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品不存在");
        }
        if (!"APPROVED".equals(spu.get("merchantStatus"))) {
            throw new BizException(ErrorCode.MERCHANT_STATUS_INVALID, "商家未通过审核或已被冻结，不能上架商品");
        }
        if (spu.get("categoryLevel") == null || ((Number) spu.get("categoryLevel")).intValue() != 2) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "商品类目必须为二级类目");
        }
        if (!"ENABLE".equals(spu.get("categoryStatus"))
                || (spu.get("parentCategoryStatus") != null && !"ENABLE".equals(spu.get("parentCategoryStatus")))) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "商品所在类目已停用，请更换类目后再上架");
        }
        long validSku = db.count("SELECT count(*) FROM sku WHERE spu_id = ? AND status = 'ENABLE' AND price > 0", id);
        if (validSku == 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "至少需要一个启用且价格大于 0 的 SKU");
        }
        Map<String, Object> warehouse = db.row("SELECT id FROM warehouse WHERE merchant_id = ? AND is_default = true LIMIT 1", merchantId);
        if (warehouse == null) {
            throw new BizException(ErrorCode.CONFLICT, "请先配置默认仓库后再上架商品");
        }
        long available = db.count(
                "SELECT COALESCE(sum(i.stock - i.locked_stock), 0) FROM inventory i JOIN sku k ON k.id = i.sku_id "
                        + "WHERE k.spu_id = ? AND k.status = 'ENABLE' AND i.warehouse_id = ?", id, warehouse.get("id"));
        if (available <= 0) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "默认仓暂无可售库存，请先入库后再上架");
        }
        db.update("UPDATE spu SET status = 'ON_SALE', updated_at = now() WHERE id = ?", id);
        return ApiResponse.ok();
    }

    @PostMapping("/products/{id}/off-sale")
    @Audit(module = "product", action = "off-sale")
    public ApiResponse<Void> offSale(@PathVariable Long id) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        int updated = db.update("UPDATE spu SET status = 'OFF_SALE', updated_at = now() WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品不存在");
        }
        return ApiResponse.ok();
    }

    @PutMapping("/skus/{id}/status")
    @Audit(module = "product", action = "sku-status")
    public ApiResponse<Void> skuStatus(@PathVariable Long id, @Valid @RequestBody SkuStatusReq req) {
        Long merchantId = AuthContext.requireActiveStaff("MERCHANT");
        if (!"ENABLE".equals(req.status()) && !"DISABLE".equals(req.status())) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "状态无效");
        }
        Map<String, Object> sku = db.row("SELECT id, spu_id, status FROM sku WHERE id = ? AND merchant_id = ?", id, merchantId);
        if (sku == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在");
        }
        long spuId = ((Number) sku.get("spuId")).longValue();
        if ("DISABLE".equals(req.status()) && "ENABLE".equals(sku.get("status"))) {
            long others = db.count("SELECT count(*) FROM sku WHERE spu_id = ? AND status = 'ENABLE' AND id <> ?", spuId, id);
            if (others == 0) {
                Map<String, Object> spu = db.row("SELECT status FROM spu WHERE id = ?", spuId);
                if (spu != null && "ON_SALE".equals(spu.get("status"))) {
                    throw new BizException(ErrorCode.CONFLICT, "至少保留一个启用 SKU；如需停用请先下架商品");
                }
            }
        }
        db.update("UPDATE sku SET status = ?, updated_at = now() WHERE id = ?", req.status(), id);
        if ("DISABLE".equals(req.status())) {
            db.update("UPDATE seckill_activity SET status = 'STOPPED', updated_at = now() WHERE sku_id = ? AND status IN ('PENDING','APPROVED')", id);
        }
        recalcPrice(((Number) sku.get("spuId")).longValue());
        return ApiResponse.ok();
    }

    private void insertSkus(long spuId, long merchantId, List<SkuReq> skus) {
        for (SkuReq s : skus) {
            if (s.price() == null || s.price().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "SKU 价格必须大于 0");
            }
            String status = s.status() != null && !s.status().isBlank() ? s.status() : "ENABLE";
            if (!"ENABLE".equals(status) && !"DISABLE".equals(status)) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "SKU 状态无效");
            }
            long exists = db.count("SELECT count(*) FROM sku WHERE sku_code = ?", s.skuCode().trim());
            if (exists > 0) {
                throw new BizException(ErrorCode.CONFLICT, "SKU 编码已存在: " + s.skuCode());
            }
            long skuId = db.insert("INSERT INTO sku (spu_id, merchant_id, sku_code, name, specs, price, status, image_url, warn_stock) "
                            + "VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?)",
                    spuId, merchantId, s.skuCode().trim(), s.name().trim(),
                    s.specs() == null ? "{}" : json(s.specs()), s.price(),
                    status, s.imageUrl(), s.warnStock() == null ? 0 : s.warnStock());
            // 新 SKU 在默认仓生成 0 库存行，ERP 库存/采购/盘点才能看到并完成首次入库
            Map<String, Object> warehouse = db.row(
                    "SELECT id FROM warehouse WHERE merchant_id = ? AND is_default = true ORDER BY id LIMIT 1", merchantId);
            if (warehouse != null) {
                db.update("INSERT INTO inventory (warehouse_id, merchant_id, sku_id, stock, locked_stock) "
                                + "VALUES (?, ?, ?, 0, 0) ON CONFLICT (warehouse_id, sku_id) DO NOTHING",
                        warehouse.get("id"), merchantId, skuId);
            }
        }
    }

    private void recalcPrice(long spuId) {
        Map<String, Object> agg = db.row("SELECT min(price) AS min_price, max(price) AS max_price FROM sku WHERE spu_id = ? AND status = 'ENABLE'", spuId);
        db.update("UPDATE spu SET min_price = ?, max_price = ?, updated_at = now() WHERE id = ?",
                agg == null ? null : agg.get("minPrice"), agg == null ? null : agg.get("maxPrice"), spuId);
    }
}
