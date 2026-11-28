package com.restaurant.orders;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record CreateOrderRequest(
        @NotBlank @Size(max = 200) String customerName,
        @NotEmpty @Size(max = 50) List<@Valid OrderItemRequest> items,
        @Size(max = 36) String restaurantId) {
}
