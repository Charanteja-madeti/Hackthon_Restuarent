package com.restaurant.catalog;

import java.math.BigDecimal;

public record MenuItemResponse(
        Integer id,
        String name,
        String description,
        BigDecimal price,
        String category) {
    public static MenuItemResponse from(MenuItem item) {
        return new MenuItemResponse(
                item.getId(),
                item.getName(),
                item.getDescription(),
                item.getPrice(),
                item.getCategory());
    }
}
