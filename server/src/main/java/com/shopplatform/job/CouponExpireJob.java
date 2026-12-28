package com.shopplatform.job;

import com.shopplatform.common.Db;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CouponExpireJob {

    private final Db db;
    private final JobLock jobLock;

    public CouponExpireJob(Db db, JobLock jobLock) {
        this.db = db;
        this.jobLock = jobLock;
    }

    @Scheduled(fixedDelay = 600000, zone = "Asia/Shanghai")
    public void run() {
        String lockToken = jobLock.tryLock("job:coupon-expire", 300);
        if (lockToken == null) {
            return;
        }
        try {
            db.update("UPDATE user_coupon SET status = 'EXPIRED', updated_at = now() WHERE status = 'UNUSED' AND expire_at < now()");
        } finally {
            jobLock.unlock("job:coupon-expire", lockToken);
        }
    }
}
