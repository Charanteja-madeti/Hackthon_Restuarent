package com.restaurant.user;

import java.time.LocalDateTime;

public record UserResponse(
        String id,
        String name,
        String email,
        String role,
        String approvalStatus,
        String phone,
        String location,
        LocalDateTime createdAt) {

    public static UserResponse from(UserEntity user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getApprovalStatus(),
                user.getPhone(),
                user.getLocation(),
                user.getCreatedAt());
    }
}
