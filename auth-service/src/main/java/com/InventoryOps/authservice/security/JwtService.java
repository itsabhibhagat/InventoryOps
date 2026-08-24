package com.InventoryOps.authservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Issues/validates access tokens and opaque refresh tokens (architecture doc Section 8).
 *
 * <p><b>Deliberate Phase-1 simplification:</b> the doc calls for asymmetric signing with rotating
 * keys published via JWKS. This uses HS256 with a single configured shared secret instead — real
 * signature verification, just without key rotation or a publishable public key. Upgrading to
 * RSA/EC + JWKS later is a contained change (this class + a new {@code /.well-known/jwks.json}
 * endpoint), not a token-format break, since callers only ever see an opaque compact JWS either way.
 *
 * <p>Per Section 39's explicit anti-pattern ("Storing every field in JWT"), the access token carries
 * only identity/org/roles — permissions are resolved fresh from the DB on each request (see
 * {@code AuthenticationFilter}), not baked into the token.
 */
@Component
public class JwtService {

    private final SecretKey signingKey;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;
    private final SecureRandom random = new SecureRandom();

    public JwtService(@Value("${app.jwt.secret}") String secret,
                       @Value("${app.jwt.access-token-ttl-minutes}") long accessTokenTtlMinutes,
                       @Value("${app.jwt.refresh-token-ttl-days}") long refreshTokenTtlDays) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 bytes for HS256");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtl = Duration.ofMinutes(accessTokenTtlMinutes);
        this.refreshTokenTtl = Duration.ofDays(refreshTokenTtlDays);
    }

    public String issueAccessToken(UUID userId, UUID organizationId, List<String> roleNames, int tokenVersion) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("org_id", organizationId.toString())
                .claim("roles", roleNames)
                .claim("tv", tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTokenTtl)))
                .signWith(signingKey)
                .compact();
    }

    /** @throws io.jsonwebtoken.JwtException if the signature is invalid or the token is expired/malformed. */
    public Claims parseAndValidate(String token) {
        return Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(token).getPayload();
    }

    /** Raw opaque refresh token — the only time the caller sees it; only its hash is ever stored. */
    public String issueOpaqueRefreshToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public Instant refreshTokenExpiry() {
        return Instant.now().plus(refreshTokenTtl);
    }

    public String hashRefreshToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
