package com.shopplatform.user;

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
@RequestMapping("/api/user/addresses")
public class AddressController {

    private final Db db;

    public AddressController(Db db) {
        this.db = db;
    }

    public record AddressReq(@NotBlank String receiver, @NotBlank String phone, @NotBlank String province,
                             @NotBlank String city, @NotBlank String district, @NotBlank String detail,
                             Boolean isDefault) {
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(db.rows("SELECT * FROM user_address WHERE user_id = ? ORDER BY is_default DESC, id DESC", userId));
    }

    @PostMapping
    @Audit(module = "address", action = "create")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody AddressReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        boolean first = db.count("SELECT count(*) FROM user_address WHERE user_id = ?", userId) == 0;
        boolean makeDefault = Boolean.TRUE.equals(req.isDefault()) || first;
        if (makeDefault) {
            db.update("UPDATE user_address SET is_default = false, updated_at = now() WHERE user_id = ?", userId);
        }
        long id = db.insert("INSERT INTO user_address (user_id, receiver, phone, province, city, district, detail, is_default) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                userId, req.receiver().trim(), req.phone().trim(), req.province().trim(), req.city().trim(),
                req.district().trim(), req.detail().trim(), makeDefault);
        return ApiResponse.ok(db.row("SELECT * FROM user_address WHERE id = ?", id));
    }

    @PutMapping("/{id}")
    @Audit(module = "address", action = "update")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody AddressReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        Map<String, Object> existing = db.row("SELECT id, is_default FROM user_address WHERE id = ? AND user_id = ?", id, userId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "地址不存在");
        }
        boolean makeDefault = Boolean.TRUE.equals(req.isDefault());
        if (makeDefault) {
            db.update("UPDATE user_address SET is_default = false, updated_at = now() WHERE user_id = ?", userId);
        }
        db.update("UPDATE user_address SET receiver = ?, phone = ?, province = ?, city = ?, district = ?, detail = ?, "
                        + "is_default = CASE WHEN ? THEN true ELSE is_default END, updated_at = now() WHERE id = ? AND user_id = ?",
                req.receiver().trim(), req.phone().trim(), req.province().trim(), req.city().trim(),
                req.district().trim(), req.detail().trim(), makeDefault, id, userId);
        return ApiResponse.ok(db.row("SELECT * FROM user_address WHERE id = ?", id));
    }

    @DeleteMapping("/{id}")
    @Audit(module = "address", action = "delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        Long userId = AuthContext.requireLogin().accountId();
        Map<String, Object> existing = db.row("SELECT id, is_default FROM user_address WHERE id = ? AND user_id = ?", id, userId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "地址不存在");
        }
        db.update("DELETE FROM user_address WHERE id = ? AND user_id = ?", id, userId);
        if (Boolean.TRUE.equals(existing.get("isDefault"))) {
            Map<String, Object> next = db.row("SELECT id FROM user_address WHERE user_id = ? ORDER BY id DESC LIMIT 1", userId);
            if (next != null) {
                db.update("UPDATE user_address SET is_default = true, updated_at = now() WHERE id = ?", next.get("id"));
            }
        }
        return ApiResponse.ok();
    }

    @PutMapping("/{id}/default")
    @Audit(module = "address", action = "set-default")
    public ApiResponse<Void> setDefault(@PathVariable Long id) {
        Long userId = AuthContext.requireLogin().accountId();
        Map<String, Object> existing = db.row("SELECT id FROM user_address WHERE id = ? AND user_id = ?", id, userId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "地址不存在");
        }
        db.update("UPDATE user_address SET is_default = false, updated_at = now() WHERE user_id = ?", userId);
        db.update("UPDATE user_address SET is_default = true, updated_at = now() WHERE id = ?", id);
        return ApiResponse.ok();
    }
}
