package com.shopplatform.job;

import com.shopplatform.payment.SettlementService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

@Component
public class SettlementJob {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final SettlementService settlementService;
    private final JobLock jobLock;

    public SettlementJob(SettlementService settlementService, JobLock jobLock) {
        this.settlementService = settlementService;
        this.jobLock = jobLock;
    }

    @Scheduled(cron = "0 0 2 * * *", zone = "Asia/Shanghai")
    public void run() {
        String lockToken = jobLock.tryLock("job:settlement", 300);
        if (lockToken == null) {
            return;
        }
        try {
            settlementService.runForDate(LocalDate.now(ZONE).minusDays(1));
        } finally {
            jobLock.unlock("job:settlement", lockToken);
        }
    }
}
