package com.shopplatform.cart;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final Db db;

    public CartController(Db db) {
        this.db = db;
    }

    public record AddItemReq(@NotNull Long skuId, @NotNull @Min(1) Integer quantity) {
    }

    public record UpdateItemReq(@Min(1) Integer quantity, Boolean checked) {
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(db.rows(
                "SELECT ci.id, ci.sku_id, ci.quantity, ci.checked, k.spu_id, k.name AS sku_name, k.specs AS sku_specs, k.image_url AS sku_image, "
                        + "k.price, k.status AS sku_status, s.name AS spu_name, s.status AS spu_status, s.main_image, "
                        + "s.merchant_id, m.shop_name, m.status AS merchant_status, m.open_status, "
                        + "c.status AS category_status, pc.status AS parent_category_status, "
                        + "COALESCE((SELECT sum(i.stock - i.locked_stock) FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id "
                        + "WHERE i.sku_id = k.id AND w.merchant_id = k.merchant_id AND w.is_default = true), 0) AS available_stock "
                        + "FROM cart_item ci JOIN sku k ON k.id = ci.sku_id JOIN spu s ON s.id = k.spu_id JOIN merchant m ON m.id = s.merchant_id "
                        + "JOIN category c ON c.id = s.category_id LEFT JOIN category pc ON pc.id = c.parent_id "
                        + "WHERE ci.user_id = ? ORDER BY ci.id DESC", userId));
    }

    @PostMapping("/items")
    @Audit(module = "cart", action = "add")
    public ApiResponse<Void> add(@Valid @RequestBody AddItemReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        Map<String, Object> sku = db.row(
                "SELECT k.id, k.status AS sku_status, s.status AS spu_status, m.status AS merchant_status, m.open_status, "
                        + "c.status AS category_status, pc.status AS parent_category_status, "
                        + "COALESCE((SELECT sum(i.stock - i.locked_stock) FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id "
                        + "WHERE i.sku_id = k.id AND w.merchant_id = k.merchant_id AND w.is_default = true), 0) AS available_stock "
                        + "FROM sku k JOIN spu s ON s.id = k.spu_id JOIN merchant m ON m.id = k.merchant_id "
                        + "JOIN category c ON c.id = s.category_id LEFT JOIN category pc ON pc.id = c.parent_id WHERE k.id = ?", req.skuId());
        if (sku == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "SKU 不存在");
        }
        if (!"ENABLE".equals(sku.get("skuStatus")) || !"ON_SALE".equals(sku.get("spuStatus"))
                || !"APPROVED".equals(sku.get("merchantStatus")) || !"OPEN".equals(sku.get("openStatus"))
                || !"ENABLE".equals(sku.get("categoryStatus"))
                || (sku.get("parentCategoryStatus") != null && !"ENABLE".equals(sku.get("parentCategoryStatus")))) {
            throw new BizException(ErrorCode.CONFLICT, "商品暂不可购买");
        }
        long available = ((Number) sku.get("availableStock")).longValue();
        Map<String, Object> existing = db.row("SELECT id, quantity FROM cart_item WHERE user_id = ? AND sku_id = ?", userId, req.skuId());
        long targetQty = req.quantity() + (existing == null ? 0 : ((Number) existing.get("quantity")).longValue());
        if (targetQty > available) {
            throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足");
        }
        if (existing == null) {
            db.insert("INSERT INTO cart_item (user_id, sku_id, quantity, checked) VALUES (?, ?, ?, true)", userId, req.skuId(), req.quantity());
        } else {
            db.update("UPDATE cart_item SET quantity = ?, updated_at = now() WHERE id = ?", targetQty, existing.get("id"));
        }
        return ApiResponse.ok();
    }

    @PutMapping("/items/{id}")
    @Audit(module = "cart", action = "update")
    public ApiResponse<Void> update(@PathVariable Long id, @Valid @RequestBody UpdateItemReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        Map<String, Object> item = db.row("SELECT id, sku_id FROM cart_item WHERE id = ? AND user_id = ?", id, userId);
        if (item == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "购物车商品不存在");
        }
        if (req.quantity() != null) {
            long available = db.count(
                    "SELECT COALESCE(sum(i.stock - i.locked_stock), 0) FROM inventory i JOIN warehouse w ON w.id = i.warehouse_id "
                            + "JOIN sku k ON k.id = i.sku_id WHERE i.sku_id = ? AND w.merchant_id = k.merchant_id AND w.is_default = true",
                    item.get("skuId"));
            if (req.quantity() > available) {
                throw new BizException(ErrorCode.STOCK_INSUFFICIENT, "库存不足");
            }
            db.update("UPDATE cart_item SET quantity = ?, updated_at = now() WHERE id = ?", req.quantity(), id);
        }
        if (req.checked() != null) {
            db.update("UPDATE cart_item SET checked = ?, updated_at = now() WHERE id = ?", req.checked(), id);
        }
        return ApiResponse.ok();
    }

    @DeleteMapping("/items/{id}")
    @Audit(module = "cart", action = "delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        Long userId = AuthContext.requireLogin().accountId();
        int updated = db.update("DELETE FROM cart_item WHERE id = ? AND user_id = ?", id, userId);
        if (updated == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "购物车商品不存在");
        }
        return ApiResponse.ok();
    }
}
