package com.shopplatform.job;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 定时任务分布式锁：Redis SET NX EX，单实例下等同顺序执行。
 */
@Component
public class JobLock {

    private final StringRedisTemplate redis;

    public JobLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public boolean tryLock(String key, long ttlSeconds) {
        Boolean ok = redis.opsForValue().setIfAbsent(key, "1", Duration.ofSeconds(ttlSeconds));
        return Boolean.TRUE.equals(ok);
    }
}
