package com.shopplatform.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private final SecretKey key;
    private final long accessSeconds;
    private final long refreshSeconds;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.access-hours:2}") long accessHours,
                      @Value("${app.jwt.refresh-days:7}") long refreshDays) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret 至少需要 32 字节");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.accessSeconds = Duration.ofHours(accessHours).toSeconds();
        this.refreshSeconds = Duration.ofDays(refreshDays).toSeconds();
    }

    public String createAccessToken(Long accountId) {
        return createToken(accountId, "access", accessSeconds);
    }

    public String createRefreshToken(Long accountId, String jti) {
        return createToken(accountId, jti, "refresh", refreshSeconds);
    }

    private String createToken(Long accountId, String type, long ttlSeconds) {
        return createToken(accountId, UUID.randomUUID().toString(), type, ttlSeconds);
    }

    private String createToken(Long accountId, String jti, String type, long ttlSeconds) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(accountId))
                .id(jti)
                .claim("typ", type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) throws JwtException {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public Long accountId(Claims claims) {
        return Long.valueOf(claims.getSubject());
    }

    public String tokenType(Claims claims) {
        return claims.get("typ", String.class);
    }

    public String jti(Claims claims) {
        return claims.getId();
    }

    public long accessTtlSeconds() {
        return accessSeconds;
    }

    public long refreshTtlSeconds() {
        return refreshSeconds;
    }
}
