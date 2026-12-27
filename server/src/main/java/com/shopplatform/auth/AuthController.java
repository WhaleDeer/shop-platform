package com.shopplatform.auth;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SmsCodeService smsCodeService;

    public AuthController(AuthService authService, SmsCodeService smsCodeService) {
        this.authService = authService;
        this.smsCodeService = smsCodeService;
    }

    public record SmsCodeReq(@NotBlank String phone, @NotBlank String scene) {
    }

    public record RegisterReq(@NotBlank String phone, @NotBlank String code, @NotBlank String password,
                              @Size(max = 64) String nickname) {
    }

    public record LoginReq(@NotBlank String loginName, @NotBlank String password) {
    }

    public record RefreshReq(@NotBlank String refreshToken) {
    }

    public record UpdateMeReq(@Size(max = 64) String nickname, @Size(max = 255) String avatarUrl) {
    }

    public record ChangePasswordReq(@NotBlank String oldPassword, @NotBlank String newPassword) {
    }

    @PostMapping("/sms-code")
    public ApiResponse<Map<String, Object>> smsCode(@Valid @RequestBody SmsCodeReq req) {
        return ApiResponse.ok(smsCodeService.send(req.phone(), req.scene()));
    }

    @PostMapping("/register")
    @Audit(module = "auth", action = "register")
    public ApiResponse<Map<String, Object>> register(@Valid @RequestBody RegisterReq req) {
        return ApiResponse.ok(authService.register(req.phone(), req.code(), req.password(), req.nickname()));
    }

    @PostMapping("/login")
    @Audit(module = "auth", action = "login")
    public ApiResponse<Map<String, Object>> login(@Valid @RequestBody LoginReq req) {
        return ApiResponse.ok(authService.login(req.loginName(), req.password()));
    }

    @PostMapping("/refresh")
    public ApiResponse<Map<String, Object>> refresh(@Valid @RequestBody RefreshReq req) {
        return ApiResponse.ok(authService.refresh(req.refreshToken()));
    }

    @PostMapping("/logout")
    @Audit(module = "auth", action = "logout")
    public ApiResponse<Void> logout(@RequestBody(required = false) RefreshReq req) {
        authService.logout(req == null ? null : req.refreshToken());
        return ApiResponse.ok();
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me() {
        return ApiResponse.ok(authService.me());
    }

    @PutMapping("/me")
    @Audit(module = "auth", action = "update-profile")
    public ApiResponse<Map<String, Object>> updateMe(@Valid @RequestBody UpdateMeReq req) {
        return ApiResponse.ok(authService.updateMe(req.nickname(), req.avatarUrl()));
    }

    @PutMapping("/me/password")
    @Audit(module = "auth", action = "change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordReq req) {
        authService.changePassword(req.oldPassword(), req.newPassword());
        return ApiResponse.ok();
    }
}
