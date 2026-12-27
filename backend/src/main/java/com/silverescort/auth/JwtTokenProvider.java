package com.silverescort.auth;

import com.silverescort.common.config.AppProperties;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Component
public class JwtTokenProvider {

    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey secretKey;
    private final long expirationSeconds;
    private final String issuer;

    public JwtTokenProvider(AppProperties appProperties) {
        AppProperties.Jwt jwt = appProperties.getJwt();
        String secret = jwt != null ? jwt.getSecret() : null;
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 UTF-8 bytes");
        }
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationSeconds = jwt.getExpirationSeconds() > 0 ? jwt.getExpirationSeconds() : 86400L;
        this.issuer = (jwt.getIssuer() == null || jwt.getIssuer().isBlank()) ? "silver-escort-platform" : jwt.getIssuer();
    }

    public String generateToken(UserEntity user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(expirationSeconds);
        return Jwts.builder()
                .issuer(issuer)
                .subject(String.valueOf(user.getId()))
                .claim("username", user.getUsername())
                .claim("displayName", user.getDisplayName())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public JwtClaims parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        Long userId = Long.valueOf(claims.getSubject());
        String username = claims.get("username", String.class);
        String roleName = claims.get("role", String.class);
        UserRole role = UserRole.valueOf(roleName);
        Instant expiresAt = claims.getExpiration().toInstant();
        return new JwtClaims(userId, username, role, expiresAt);
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }

    public record JwtClaims(
            Long userId,
            String username,
            UserRole role,
            Instant expiresAt
    ) {
    }
}
