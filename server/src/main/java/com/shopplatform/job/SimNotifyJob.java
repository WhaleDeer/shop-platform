package com.shopplatform.job;

import com.shopplatform.common.Db;
import com.shopplatform.payment.SimChannelService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class SimNotifyJob {

    private static final Logger log = LoggerFactory.getLogger(SimNotifyJob.class);

    private final Db db;
    private final JobLock jobLock;
    private final SimChannelService simChannelService;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public SimNotifyJob(Db db, JobLock jobLock, SimChannelService simChannelService) {
        this.db = db;
        this.jobLock = jobLock;
        this.simChannelService = simChannelService;
    }

    @Scheduled(fixedDelay = 2000, zone = "Asia/Shanghai")
    public void run() {
        String lockToken = jobLock.tryLock("job:sim-notify", 300);
        if (lockToken == null) {
            return;
        }
        try {
            List<Map<String, Object>> list = db.rows(
                    "SELECT n.*, t.channel FROM sim_channel_notify n JOIN sim_channel_trade t ON t.id = n.trade_id "
                            + "WHERE n.status = 'PENDING' AND n.next_retry_at <= now() ORDER BY n.id LIMIT 20");
            for (Map<String, Object> n : list) {
                deliver(n);
            }
        } finally {
            jobLock.unlock("job:sim-notify", lockToken);
        }
    }

    private void deliver(Map<String, Object> n) {
        long id = ((Number) n.get("id")).longValue();
        Map<String, Object> refreshed;
        try {
            refreshed = simChannelService.refreshNotify(n);
        } catch (Exception e) {
            refreshed = n;
            log.warn("刷新模拟回调签名失败 notifyId={} error={}", id, e.getMessage());
        }
        String channel = String.valueOf(refreshed.get("channel"));
        String url = simChannelService.getBaseUrl() + "/api/pay/callback/" + channel;
        boolean ok = false;
        String error = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .header("X-Sim-Signature", String.valueOf(refreshed.get("signature")))
                    .header("X-Sim-Timestamp", String.valueOf(refreshed.get("timestamp")))
                    .header("X-Sim-Nonce", String.valueOf(refreshed.get("nonce")))
                    .POST(HttpRequest.BodyPublishers.ofString(String.valueOf(refreshed.get("payload"))))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            ok = response.statusCode() == 200 && "SUCCESS".equals(response.body().trim());
            if (!ok) {
                error = "HTTP " + response.statusCode() + " " + response.body();
            }
        } catch (Exception e) {
            error = e.getMessage();
        }
        int attempts = ((Number) n.get("attempts")).intValue() + 1;
        if (ok) {
            db.update("UPDATE sim_channel_notify SET status = 'SUCCESS', attempts = ?, updated_at = now() WHERE id = ?", attempts, id);
        } else if (attempts >= 10) {
            db.update("UPDATE sim_channel_notify SET status = 'FAILED', attempts = ?, last_error = ?, updated_at = now() WHERE id = ?",
                    attempts, truncate(error), id);
        } else {
            long delay = Math.min(5L * (1L << (attempts - 1)), 120L);
            db.update("UPDATE sim_channel_notify SET attempts = ?, last_error = ?, next_retry_at = now() + (? * interval '1 second'), updated_at = now() WHERE id = ?",
                    attempts, truncate(error), delay, id);
        }
        if (!ok) {
            log.warn("模拟渠道回调投递失败 notifyId={} attempts={} error={}", id, attempts, error);
        }
    }

    private static String truncate(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > 500 ? s.substring(0, 500) : s;
    }
}
