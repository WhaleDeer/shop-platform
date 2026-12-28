package com.shopplatform.job;

import com.shopplatform.common.Db;
import com.shopplatform.config.ConfigService;
import com.shopplatform.trade.OrderService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class OrderTimeoutJob {

    private final Db db;
    private final ConfigService config;
    private final OrderService orderService;
    private final JobLock jobLock;

    public OrderTimeoutJob(Db db, ConfigService config, OrderService orderService, JobLock jobLock) {
        this.db = db;
        this.config = config;
        this.orderService = orderService;
        this.jobLock = jobLock;
    }

    @Scheduled(fixedDelay = 30000, zone = "Asia/Shanghai")
    public void run() {
        String lockToken = jobLock.tryLock("job:order-timeout", 300);
        if (lockToken == null) {
            return;
        }
        try {
            int timeoutMinutes = config.getInt("order_timeout_minutes", 30);
            List<Map<String, Object>> orders = db.rows(
                    "SELECT id FROM trade_order WHERE status = 'PENDING_PAY' AND created_at < now() - (? * interval '1 minute') "
                            + "ORDER BY id LIMIT 100", timeoutMinutes);
            for (Map<String, Object> order : orders) {
                try {
                    orderService.cancelTimeout(((Number) order.get("id")).longValue());
                } catch (Exception ignored) {
                    // 单个订单失败不影响其他订单
                }
            }
        } finally {
            jobLock.unlock("job:order-timeout", lockToken);
        }
    }
}
