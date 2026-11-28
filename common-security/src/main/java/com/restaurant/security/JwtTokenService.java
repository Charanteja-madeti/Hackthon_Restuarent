package com.restaurant.security;

import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class JwtTokenService {
    private static final long TOKEN_LIFETIME_SECONDS = 7 * 24 * 60 * 60;
    private static final Set<String> ALLOWED_ROLES = Set.of("user", "admin", "delivery_agent");

    private final String secret;
    private final ObjectMapper objectMapper;
    private final TokenRevocationStore revocationStore;

    public JwtTokenService(String secret, ObjectMapper objectMapper, TokenRevocationStore revocationStore) {
        this.secret = secret;
        this.objectMapper = objectMapper;
        this.revocationStore = revocationStore;
    }

    public IssuedToken issue(String subject, String role) {
        if (subject == null || subject.isBlank() || !ALLOWED_ROLES.contains(role)) {
            throw new IllegalArgumentException("A valid user and role are required to issue a token.");
        }

        long issuedAt = Instant.now().getEpochSecond();
        long expiresAt = issuedAt + TOKEN_LIFETIME_SECONDS;
        Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", subject);
        claims.put("role", role);
        claims.put("jti", UUID.randomUUID().toString());
        claims.put("iat", issuedAt);
        claims.put("exp", expiresAt);

        String unsigned = encode(header) + "." + encode(claims);
        return new IssuedToken(unsigned + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(unsigned)),
                expiresAt);
    }

    public void validateConfiguration() {
        sign("configuration-check");
    }

    public Optional<JwtPrincipal> verify(String token) {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            return Optional.empty();
        }

        try {
            JsonNode header = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[0]));
            if (!"HS256".equals(header.path("alg").asText())) {
                return Optional.empty();
            }

            String unsigned = parts[0] + "." + parts[1];
            byte[] suppliedSignature = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(sign(unsigned), suppliedSignature)) {
                return Optional.empty();
            }

            JsonNode claims = objectMapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
            String subject = claims.path("sub").asText("");
            String role = claims.path("role").asText("");
            String tokenId = claims.path("jti").asText("");
            long expiresAt = claims.path("exp").asLong(0);
            if (subject.isBlank() || tokenId.isBlank() || !ALLOWED_ROLES.contains(role)
                    || expiresAt <= Instant.now().getEpochSecond() || revocationStore.isRevoked(tokenId)) {
                return Optional.empty();
            }

            return Optional.of(new JwtPrincipal(subject, role, tokenId, expiresAt));
        } catch (IllegalArgumentException | IOException exception) {
            return Optional.empty();
        }
    }

    private String encode(Object value) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(objectMapper.writeValueAsBytes(value));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not encode an authentication token.", exception);
        }
    }

    private byte[] sign(String value) {
        byte[] key = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new ServiceUnavailableException("JWT_SECRET must be set to at least 32 bytes.");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not sign an authentication token.", exception);
        }
    }

    public record IssuedToken(String value, long expiresAt) {
    }
}
