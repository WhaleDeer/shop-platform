package com.shopplatform.trade;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/merchant")
public class MerchantOrderController {

    private final OrderService orderService;
    private final ReviewService reviewService;

    public MerchantOrderController(OrderService orderService, ReviewService reviewService) {
        this.orderService = orderService;
        this.reviewService = reviewService;
    }

    public record ReplyReq(@NotBlank String content) {
    }

    @GetMapping("/orders")
    public ApiResponse<PageResult<Map<String, Object>>> orders(@RequestParam(required = false) String status,
                                                               @RequestParam(defaultValue = "1") int page,
                                                               @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(orderService.merchantOrders(merchantId, status, page, pageSize));
    }

    @GetMapping("/orders/{orderNo}")
    public ApiResponse<Map<String, Object>> orderDetail(@PathVariable String orderNo) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(orderService.merchantOrderDetail(merchantId, orderNo));
    }

    @GetMapping("/reviews")
    public ApiResponse<PageResult<Map<String, Object>>> reviews(@RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "10") int pageSize) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(reviewService.merchantReviews(merchantId, page, pageSize));
    }

    @PostMapping("/reviews/{id}/reply")
    @Audit(module = "review", action = "reply")
    public ApiResponse<Map<String, Object>> reply(@PathVariable Long id, @Valid @RequestBody ReplyReq req) {
        Long merchantId = AuthContext.requireStaff("MERCHANT");
        return ApiResponse.ok(reviewService.reply(merchantId, id, req.content()));
    }
}
