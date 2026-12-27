package com.shopplatform.admin;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.BizException;
import com.shopplatform.common.Db;
import com.shopplatform.common.ErrorCode;
import com.shopplatform.config.ConfigService;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/configs")
public class AdminConfigController {

    private final Db db;
    private final ConfigService configService;

    public AdminConfigController(Db db, ConfigService configService) {
        this.db = db;
        this.configService = configService;
    }

    public record ConfigItem(@NotBlank String key, @NotNull String value) {
    }

    public record UpdateConfigReq(@NotNull @Valid List<ConfigItem> items) {
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        AuthContext.requireAdmin(false);
        return ApiResponse.ok(db.rows("SELECT * FROM platform_config ORDER BY id"));
    }

    @PutMapping
    @Audit(module = "config", action = "update")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<List<Map<String, Object>>> update(@Valid @RequestBody UpdateConfigReq req) {
        AuthContext.requireAdmin(true);
        for (ConfigItem item : req.items()) {
            Map<String, Object> existing = db.row("SELECT id FROM platform_config WHERE key = ?", item.key());
            if (existing == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "配置项不存在: " + item.key());
            }
            validate(item.key(), item.value());
            db.update("UPDATE platform_config SET value = ?, updated_at = now() WHERE key = ?", item.value().trim(), item.key());
        }
        configService.evictAll();
        return list();
    }

    private void validate(String key, String value) {
        try {
            switch (key) {
                case "default_commission_rate" -> {
                    BigDecimal rate = new BigDecimal(value.trim());
                    if (rate.compareTo(BigDecimal.ZERO) < 0 || rate.compareTo(BigDecimal.ONE) >= 0) {
                        throw new BizException(ErrorCode.VALIDATION_ERROR, "默认佣金率需在 [0, 1) 之间");
                    }
                }
                case "order_timeout_minutes", "auto_complete_days", "after_sale_days" -> {
                    int v = Integer.parseInt(value.trim());
                    if (v < 1) {
                        throw new BizException(ErrorCode.VALIDATION_ERROR, key + " 必须为正整数");
                    }
                }
                case "site_name" -> {
                    if (value.isBlank()) {
                        throw new BizException(ErrorCode.VALIDATION_ERROR, "站点名称不能为空");
                    }
                }
                default -> {
                }
            }
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, key + " 必须为数字");
        }
    }
}
