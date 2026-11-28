package com.restaurant.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RestaurantRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 500) String address) {
}
