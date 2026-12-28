package com.shopplatform.job;

import com.shopplatform.payment.ReconciliationService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

@Component
public class ReconciliationJob {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ReconciliationService reconciliationService;
    private final JobLock jobLock;

    public ReconciliationJob(ReconciliationService reconciliationService, JobLock jobLock) {
        this.reconciliationService = reconciliationService;
        this.jobLock = jobLock;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Shanghai")
    public void run() {
        String lockToken = jobLock.tryLock("job:reconciliation", 300);
        if (lockToken == null) {
            return;
        }
        try {
            reconciliationService.runForDate(LocalDate.now(ZONE).minusDays(1));
        } finally {
            jobLock.unlock("job:reconciliation", lockToken);
        }
    }
}
