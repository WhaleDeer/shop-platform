package com.shopplatform.trade;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.common.PageResult;
import com.shopplatform.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;
    private final ReviewService reviewService;

    public OrderController(OrderService orderService, ReviewService reviewService) {
        this.orderService = orderService;
        this.reviewService = reviewService;
    }

    public record PreviewReq(@NotNull @Valid List<OrderService.OrderItemReq> items) {
    }

    public record ReviewReq(@NotNull @Min(1) @Max(5) Integer rating, String content, List<String> images, Boolean anonymous) {
    }

    @PostMapping("/preview")
    public ApiResponse<Map<String, Object>> preview(@Valid @RequestBody PreviewReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(orderService.preview(userId, req.items()));
    }

    @PostMapping
    @Audit(module = "order", action = "create")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody OrderService.CreateOrderReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(orderService.create(userId, req));
    }

    @PostMapping("/seckill")
    @Audit(module = "order", action = "create-seckill")
    public ApiResponse<Map<String, Object>> createSeckill(@Valid @RequestBody OrderService.SeckillOrderReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(orderService.createSeckill(userId, req));
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String status,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "10") int pageSize) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(orderService.userOrders(userId, status, page, pageSize));
    }

    @GetMapping("/{orderNo}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String orderNo) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(orderService.userOrderDetail(userId, orderNo));
    }

    @PostMapping("/{orderNo}/cancel")
    @Audit(module = "order", action = "cancel")
    public ApiResponse<Void> cancel(@PathVariable String orderNo) {
        Long userId = AuthContext.requireLogin().accountId();
        orderService.cancelByUser(userId, orderNo);
        return ApiResponse.ok();
    }

    @PostMapping("/{orderNo}/confirm-receive")
    @Audit(module = "order", action = "confirm-receive")
    public ApiResponse<Void> confirmReceive(@PathVariable String orderNo) {
        Long userId = AuthContext.requireLogin().accountId();
        orderService.confirmReceive(userId, orderNo);
        return ApiResponse.ok();
    }

    @PostMapping("/{orderNo}/items/{itemId}/review")
    @Audit(module = "review", action = "create")
    public ApiResponse<Map<String, Object>> review(@PathVariable String orderNo, @PathVariable Long itemId,
                                                   @Valid @RequestBody ReviewReq req) {
        Long userId = AuthContext.requireLogin().accountId();
        return ApiResponse.ok(reviewService.createReview(userId, orderNo, itemId, req.rating(), req.content(),
                req.images(), Boolean.TRUE.equals(req.anonymous())));
    }
}
