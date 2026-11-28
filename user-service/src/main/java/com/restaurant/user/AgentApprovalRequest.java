package com.restaurant.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AgentApprovalRequest(
        @NotBlank @Pattern(regexp = "approved|rejected") String status) {
}
