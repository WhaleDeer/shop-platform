package com.shopplatform.trade;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AfterSaleController {

    private final AfterSaleService afterSaleService;

    public AfterSaleController(AfterSaleService afterSaleService) {
        this.afterSaleService = afterSaleService;
    }

    public record ApplyReq(@NotNull Long orderItemId, @NotBlank String type, @NotBlank String reason,
                           String description, List<String> images) {
    }

    public record ReturnShipmentReq(@NotBlank String company, @NotBlank String trackingNo) {
    }

    public record RejectReq(@NotBlank String reason) {
    }

    @PostMapping("/after-sales")
    @Audit(module = "after-sale", action = "apply")
    public ApiResponse<Map<String, Object>> apply(@Valid @RequestBody ApplyReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(afterSaleService.create(userId, req.orderItemId(), req.type(), req.reason(), req.description(), req.images()));
    }

    @GetMapping("/after-sales")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(afterSaleService.userList(userId, page, pageSize));
    }

    @GetMapping("/after-sales/{no}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String no) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(afterSaleService.userDetail(userId, no));
    }

    @PostMapping("/after-sales/{no}/cancel")
    @Audit(module = "after-sale", action = "cancel")
    public ApiResponse<Void> cancel(@PathVariable String no) {
        Long userId = AuthContext.requireLogin().accountId();
        afterSaleService.cancel(userId, no);
        return ApiResponse.ok();
    }

    @PostMapping("/after-sales/{no}/return-shipment")
    @Audit(module = "after-sale", action = "return-shipment")
    public ApiResponse<Void> returnShipment(@PathVariable String no, @Valid @RequestBody ReturnShipmentReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        afterSaleService.returnShipment(userId, no, req.company(), req.trackingNo());
        return ApiResponse.ok();
    }

    // ============ 商家处理 ============

    @GetMapping("/merchant/after-sales")
    public ApiResponse<PageResult<Map<String, Object>>> merchantList(@RequestParam(required = false) String status,
                                                                     @RequestParam(defaultValue = "1") int page,
                                                                     @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(afterSaleService.merchantList(merchantId, status, page, pageSize));
    }

    @GetMapping("/merchant/after-sales/{no}")
    public ApiResponse<Map<String, Object>> merchantDetail(@PathVariable String no) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(afterSaleService.merchantDetail(merchantId, no));
    }

    @PostMapping("/merchant/after-sales/{no}/approve")
    @Audit(module = "after-sale", action = "approve")
    public ApiResponse<Map<String, Object>> approve(@PathVariable String no) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(afterSaleService.approve(merchantId, no));
    }

    @PostMapping("/merchant/after-sales/{no}/reject")
    @Audit(module = "after-sale", action = "reject")
    public ApiResponse<Map<String, Object>> reject(@PathVariable String no, @Valid @RequestBody RejectReq req) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(afterSaleService.reject(merchantId, no, req.reason()));
    }

    @PostMapping("/merchant/after-sales/{no}/confirm-received")
    @Audit(module = "after-sale", action = "confirm-received")
    public ApiResponse<Map<String, Object>> confirmReceived(@PathVariable String no) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(afterSaleService.confirmReceived(merchantId, no));
    }
}
