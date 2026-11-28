package com.restaurant.security;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;

public class TokenRevocationStore {
    private final JdbcTemplate jdbcTemplate;

    public TokenRevocationStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean isRevoked(String tokenId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM revoked_api_tokens WHERE token_id = ? AND expires_at > CURRENT_TIMESTAMP",
                Integer.class,
                tokenId);
        return count != null && count > 0;
    }

    public void revoke(JwtPrincipal principal) {
        jdbcTemplate.update(
                "INSERT IGNORE INTO revoked_api_tokens (token_id, expires_at) VALUES (?, ?)",
                principal.tokenId(),
                Timestamp.from(Instant.ofEpochSecond(principal.expiresAt())));
    }
}
