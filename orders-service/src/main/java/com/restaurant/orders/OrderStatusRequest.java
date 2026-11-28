package com.restaurant.orders;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record OrderStatusRequest(
        @NotBlank @Pattern(regexp = "current|completed|cancelled|failed") String status) {
}
