package com.shopplatform.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * JdbcTemplate 轻量封装：查询结果行键转 camelCase、JSONB 解析为 JSON 节点、
 * timestamptz 统一为 Asia/Shanghai 的 OffsetDateTime。
 */
@Component
public class Db {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JdbcTemplate jdbc;

    public Db(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public List<Map<String, Object>> rows(String sql, Object... args) {
        List<Map<String, Object>> raw = jdbc.queryForList(sql, args);
        List<Map<String, Object>> out = new ArrayList<>(raw.size());
        for (Map<String, Object> m : raw) {
            out.add(convertRow(m));
        }
        return out;
    }

    public Map<String, Object> row(String sql, Object... args) {
        List<Map<String, Object>> list = rows(sql, args);
        return list.isEmpty() ? null : list.get(0);
    }

    public int update(String sql, Object... args) {
        return jdbc.update(sql, args);
    }

    public long insert(String sql, Object... args) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, new String[]{"id"});
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, kh);
        Number key = kh.getKey();
        return key == null ? 0L : key.longValue();
    }

    public long count(String sql, Object... args) {
        Long v = jdbc.queryForObject(sql, Long.class, args);
        return v == null ? 0L : v;
    }

    public PageResult<Map<String, Object>> page(String countSql, String dataSql, int page, int pageSize, Object... args) {
        int p = Math.max(1, page);
        int ps = Math.min(100, Math.max(1, pageSize));
        long total = count(countSql, args);
        Object[] full = new Object[args.length + 2];
        System.arraycopy(args, 0, full, 0, args.length);
        full[args.length] = ps;
        full[args.length + 1] = (long) (p - 1) * ps;
        List<Map<String, Object>> list = rows(dataSql + " LIMIT ? OFFSET ?", full);
        return PageResult.of(list, total, p, ps);
    }

    public static Map<String, Object> convertRow(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            out.put(toCamel(e.getKey()), convertValue(e.getValue()));
        }
        return out;
    }

    private static Object convertValue(Object v) {
        if (v instanceof Timestamp ts) {
            return ts.toInstant().atZone(ZONE).toOffsetDateTime();
        }
        if (v instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        if (v instanceof PGobject pg) {
            String val = pg.getValue();
            if ("jsonb".equals(pg.getType()) || "json".equals(pg.getType())) {
                try {
                    JsonNode node = MAPPER.readTree(val);
                    return MAPPER.convertValue(node, Object.class);
                } catch (Exception ex) {
                    return val;
                }
            }
            return val;
        }
        return v;
    }

    public static String toCamel(String s) {
        if (s == null || s.indexOf('_') < 0) {
            return s == null ? null : s.toLowerCase(Locale.ROOT);
        }
        String lower = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        boolean upper = false;
        for (char c : lower.toCharArray()) {
            if (c == '_') {
                upper = true;
            } else if (upper) {
                sb.append(Character.toUpperCase(c));
                upper = false;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
