package com.shopplatform.catalog;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
@RequestMapping("/api/admin/categories")
public class AdminCategoryController {

    private final Db db;
    private final CategoryService categoryService;

    public AdminCategoryController(Db db, CategoryService categoryService) {
        this.db = db;
        this.categoryService = categoryService;
    }

    public record CategoryReq(Long parentId, @NotBlank String name, Integer sort, String iconUrl, String status) {
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(categoryService.tree(false));
    }

    @PostMapping
    @Audit(module = "category", action = "create")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody CategoryReq req) {
        AuthContext.requireAdmin(false);
        int level = 1;
        if (req.parentId() != null) {
            Map<String, Object> parent = db.row("SELECT id, level FROM category WHERE id = ?", req.parentId());
            if (parent == null || ((Number) parent.get("level")).intValue() != 1) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "父类目不存在或不是一级类目");
            }
            level = 2;
        }
        String status = req.status() != null && !req.status().isBlank() ? req.status() : "ENABLE";
        if (!"ENABLE".equals(status) && !"DISABLE".equals(status)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "状态无效");
        }
        long id = db.insert("INSERT INTO category (parent_id, name, level, sort, icon_url, status) VALUES (?, ?, ?, ?, ?, ?)",
                req.parentId(), req.name().trim(), level, req.sort() == null ? 0 : req.sort(), req.iconUrl(), status);
        return ApiResponse.ok(db.row("SELECT id, parent_id, name, level, sort, icon_url, status FROM category WHERE id = ?", id));
    }

    @PutMapping("/{id}")
    @Audit(module = "category", action = "update")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody CategoryReq req) {
        AuthContext.requireAdmin(false);
        Map<String, Object> existing = db.row("SELECT id FROM category WHERE id = ?", id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "类目不存在");
        }
        String status = req.status() != null && !req.status().isBlank() ? req.status() : "ENABLE";
        if (!"ENABLE".equals(status) && !"DISABLE".equals(status)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "状态无效");
        }
        db.update("UPDATE category SET name = ?, sort = ?, icon_url = COALESCE(?, icon_url), status = ?, updated_at = now() WHERE id = ?",
                req.name().trim(), req.sort() == null ? 0 : req.sort(), req.iconUrl(), status, id);
        return ApiResponse.ok(db.row("SELECT id, parent_id, name, level, sort, icon_url, status FROM category WHERE id = ?", id));
    }

    @DeleteMapping("/{id}")
    @Audit(module = "category", action = "delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        AuthContext.requireAdmin(false);
        Map<String, Object> existing = db.row("SELECT id FROM category WHERE id = ?", id);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "类目不存在");
        }
        if (db.count("SELECT count(*) FROM category WHERE parent_id = ?", id) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "类目下存在子类目，不能删除");
        }
        if (db.count("SELECT count(*) FROM spu WHERE category_id = ?", id) > 0) {
            throw new BizException(ErrorCode.CONFLICT, "类目下存在商品，不能删除");
        }
        db.update("DELETE FROM category WHERE id = ?", id);
        return ApiResponse.ok();
    }
}
