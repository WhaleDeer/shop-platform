package com.shopplatform.auth;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 开发模式专用：查看最近发送的短信验证码，生产环境（expose-dev-code=false）返回 404。
 */
@RestController
@RequestMapping("/api/admin/dev/sms-codes")
public class DevSmsController {

    private final SmsCodeService smsCodeService;

    public DevSmsController(SmsCodeService smsCodeService) {
        this.smsCodeService = smsCodeService;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        AuthContext.requireAdmin(true);
        return ApiResponse.ok(smsCodeService.devLogs());
    }
}
