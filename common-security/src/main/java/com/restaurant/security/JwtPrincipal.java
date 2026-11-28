package com.restaurant.security;

public record JwtPrincipal(String subject, String role, String tokenId, long expiresAt) {
}
