package com.restaurant.user;

public record AuthResponse(String token, long expiresAt, UserResponse user) {
}
