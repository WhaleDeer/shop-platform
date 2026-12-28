package com.shopplatform.config;

import com.shopplatform.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 公开配置：仅暴露用户端/后台品牌展示所需的非敏感项，供 site_name 真正生效。
 */
@RestController
@RequestMapping("/api/config")
public class PublicConfigController {

    private final ConfigService configService;

    public PublicConfigController(ConfigService configService) {
        this.configService = configService;
    }

    @GetMapping("/public")
    public ApiResponse<Map<String, Object>> publicConfig() {
        String siteName = configService.get("site_name");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("siteName", siteName == null || siteName.isBlank() ? "鲸鹿商城" : siteName);
        return ApiResponse.ok(result);
    }
}
