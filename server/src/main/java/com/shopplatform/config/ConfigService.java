package com.shopplatform.config;

import com.shopplatform.common.Db;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ConfigService {

    private static final long TTL_MS = 30_000;

    private record Entry(String value, long expireAt) {
    }

    private final Db db;
    private final Map<String, Entry> cache = new ConcurrentHashMap<>();

    public ConfigService(Db db) {
        this.db = db;
    }

    public String get(String key) {
        Entry e = cache.get(key);
        long now = System.currentTimeMillis();
        if (e != null && e.expireAt() > now) {
            return e.value();
        }
        Map<String, Object> row = db.row("SELECT value FROM platform_config WHERE key = ?", key);
        if (row == null) {
            return null;
        }
        String value = String.valueOf(row.get("value"));
        cache.put(key, new Entry(value, now + TTL_MS));
        return value;
    }

    public int getInt(String key, int defaultValue) {
        String v = get(key);
        if (v == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public BigDecimal getDecimal(String key, BigDecimal defaultValue) {
        String v = get(key);
        if (v == null) {
            return defaultValue;
        }
        try {
            return new BigDecimal(v.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public void evictAll() {
        cache.clear();
    }
}
