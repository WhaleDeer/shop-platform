package com.shopplatform.job;

import com.shopplatform.common.Db;
import com.shopplatform.config.ConfigService;
import com.shopplatform.trade.OrderService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class AutoCompleteJob {

    private final Db db;
    private final ConfigService config;
    private final OrderService orderService;
    private final JobLock jobLock;

    public AutoCompleteJob(Db db, ConfigService config, OrderService orderService, JobLock jobLock) {
        this.db = db;
        this.config = config;
        this.orderService = orderService;
        this.jobLock = jobLock;
    }

    @Scheduled(fixedDelay = 300000, zone = "Asia/Shanghai")
    public void run() {
        String lockToken = jobLock.tryLock("job:auto-complete", 300);
        if (lockToken == null) {
            return;
        }
        try {
            int days = config.getInt("auto_complete_days", 7);
            List<Map<String, Object>> orders = db.rows(
                    "SELECT id FROM trade_order WHERE status = 'SHIPPED' AND ship_time < now() - (? * interval '1 day') ORDER BY id LIMIT 100", days);
            for (Map<String, Object> order : orders) {
                try {
                    orderService.autoComplete(((Number) order.get("id")).longValue());
                } catch (Exception ignored) {
                    // 单个订单失败不影响其他订单
                }
            }
        } finally {
            jobLock.unlock("job:auto-complete", lockToken);
        }
    }
}
