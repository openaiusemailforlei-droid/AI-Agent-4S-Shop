package com.foursshop.agent.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Issues and validates signed JWT access tokens.
 *
 * <p>Only identity and role claims are stored in the token. Business permissions
 * are still checked in application services using the verified principal.</p>
 */
@Component
public class JwtTokenService {

    private final SecretKey signingKey;
    private final long expirationSeconds;

    /**
     * Creates the JWT service from externalized configuration.
     *
     * @param base64Secret Base64-encoded HMAC key with at least 256 bits
     * @param expirationSeconds token lifetime in seconds
     * @implNote Called by Spring dependency injection at application startup.
     */
    public JwtTokenService(
            @Value("${security.jwt.secret}") String base64Secret,
            @Value("${security.jwt.expiration-seconds:3600}") long expirationSeconds
    ) {
        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret));
        this.expirationSeconds = expirationSeconds;
    }

    /**
     * Issues a signed access token for an authenticated IAM user.
     *
     * @param user verified account and role information
     * @return compact signed JWT string
     * @implNote Called by AuthenticationService.login only after password verification.
     */
    public String issueToken(AuthenticatedUser user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.username())
                .claim("uid", user.userId().toString())
                .claim("tid", user.tenantId().toString())
                .claim("displayName", user.displayName())
                .claim("roles", user.roles())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Validates a token signature/expiry and reconstructs the trusted principal.
     *
     * @param token compact JWT from the Authorization header
     * @return verified identity and roles
     * @throws io.jsonwebtoken.JwtException when token signature or claims are invalid
     * @implNote Called by JwtAuthenticationFilter for each request with a Bearer token.
     */
    public AuthenticatedUser parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        List<?> rawRoles = claims.get("roles", List.class);
        List<String> roles = rawRoles == null
                ? List.of()
                : rawRoles.stream().map(Object::toString).toList();

        return new AuthenticatedUser(
                UUID.fromString(claims.get("uid", String.class)),
                UUID.fromString(claims.get("tid", String.class)),
                claims.getSubject(),
                claims.get("displayName", String.class),
                roles
        );
    }

    /**
     * Returns the configured access-token lifetime.
     *
     * @return lifetime in seconds
     * @implNote Called by AuthenticationService when constructing the login response.
     */
    public long getExpirationSeconds() {
        return expirationSeconds;
    }
}
