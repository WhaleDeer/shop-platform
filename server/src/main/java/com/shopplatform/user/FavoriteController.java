package com.shopplatform.user;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/user/favorites")
public class FavoriteController {

    private final Db db;

    public FavoriteController(Db db) {
        this.db = db;
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        Long userId = AuthContext.requireLogin().accountId();
        long total = db.count("SELECT count(*) FROM user_favorite WHERE user_id = ?", userId);
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        List<Map<String, Object>> list = db.rows(
                "SELECT f.id, f.spu_id, f.created_at, s.name, s.subtitle, s.main_image, s.min_price, s.max_price, s.status, s.sales_count, s.merchant_id, m.shop_name "
                        + "FROM user_favorite f JOIN spu s ON s.id = f.spu_id JOIN merchant m ON m.id = s.merchant_id "
                        + "WHERE f.user_id = ? ORDER BY f.id DESC LIMIT ? OFFSET ?", userId, ps, (long) (p - 1) * ps);
        return ApiResponse.ok(PageResult.of(list, total, p, ps));
    }

    @PostMapping("/{spuId}")
    @Audit(module = "favorite", action = "add")
    public ApiResponse<Void> add(@PathVariable Long spuId) {
        Long userId = AuthContext.requireLogin().accountId();
        Map<String, Object> spu = db.row("SELECT id FROM spu WHERE id = ?", spuId);
        if (spu == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "商品不存在");
        }
        db.update("INSERT INTO user_favorite (user_id, spu_id) VALUES (?, ?) ON CONFLICT (user_id, spu_id) DO NOTHING", userId, spuId);
        return ApiResponse.ok();
    }

    @DeleteMapping("/{spuId}")
    @Audit(module = "favorite", action = "remove")
    public ApiResponse<Void> remove(@PathVariable Long spuId) {
        Long userId = AuthContext.requireLogin().accountId();
        db.update("DELETE FROM user_favorite WHERE user_id = ? AND spu_id = ?", userId, spuId);
        return ApiResponse.ok();
    }
}
