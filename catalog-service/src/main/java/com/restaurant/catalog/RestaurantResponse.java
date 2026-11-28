package com.restaurant.catalog;

import java.time.LocalDateTime;

public record RestaurantResponse(String id, String name, String address, LocalDateTime createdAt) {
    public static RestaurantResponse from(Restaurant restaurant) {
        return new RestaurantResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getAddress(),
                restaurant.getCreatedAt());
    }
}
