package com.shopplatform.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.shopplatform.security.AuthContext;
import com.shopplatform.security.AuthPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Iterator;
import java.util.Map;

@Aspect
@Component
public class AuditAspect {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JdbcTemplate jdbcTemplate;

    public AuditAspect(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Around("@annotation(audit)")
    public Object around(ProceedingJoinPoint pjp, Audit audit) throws Throwable {
        try {
            Object result = pjp.proceed();
            writeAudit(audit, "SUCCESS", null, pjp.getArgs());
            return result;
        } catch (Throwable t) {
            writeAudit(audit, "FAILED", t.getMessage(), pjp.getArgs());
            throw t;
        }
    }

    private void writeAudit(Audit audit, String status, String error, Object[] args) {
        try {
            AuthPrincipal p = AuthContext.current();
            String ip = currentIp();
            String detail = buildDetail(status, error, args);
            jdbcTemplate.update(
                    "INSERT INTO audit_log (account_id, actor_name, merchant_id, module, action, target_type, target_id, detail, ip) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)",
                    p != null ? p.accountId() : null,
                    p != null ? p.loginName() : null,
                    p != null ? p.merchantId() : null,
                    audit.module(),
                    audit.action(),
                    status,
                    null,
                    detail,
                    ip);
        } catch (Exception e) {
            // 审计失败不影响业务
        }
    }

    private String currentIp() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return null;
        }
        HttpServletRequest req = attrs.getRequest();
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }

    private static String buildDetail(String status, String error, Object[] args) {
        try {
            ObjectNode node = MAPPER.createObjectNode();
            node.put("status", status);
            if (error != null) {
                node.put("error", error.length() > 300 ? error.substring(0, 300) : error);
            }
            var arr = node.putArray("args");
            for (Object arg : args) {
                if (arg == null) {
                    arr.addNull();
                    continue;
                }
                String cls = arg.getClass().getName();
                if (cls.startsWith("jakarta.servlet") || cls.startsWith("org.springframework")) {
                    continue;
                }
                try {
                    JsonNode json = MAPPER.valueToTree(arg);
                    mask(json);
                    arr.add(json);
                } catch (Exception ex) {
                    arr.add(String.valueOf(arg));
                }
            }
            String s = node.toString();
            return s.length() > 4000 ? s.substring(0, 4000) : s;
        } catch (Exception e) {
            return "{\"status\":\"" + status + "\"}";
        }
    }

    private static void mask(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                String key = e.getKey().toLowerCase();
                if (key.contains("password") || key.contains("token") || key.contains("secret")) {
                    ((ObjectNode) node).put(e.getKey(), "***");
                } else {
                    mask(e.getValue());
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                mask(child);
            }
        }
    }
}
