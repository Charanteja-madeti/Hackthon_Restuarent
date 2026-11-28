package com.restaurant.orders;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.fasterxml.jackson.databind.JsonNode;

public record OrderResponse(
        String id,
        String userId,
        String restaurantId,
        String customerName,
        JsonNode items,
        BigDecimal total,
        String status,
        String deliveryAgentId,
        String deliveryAgentName,
        LocalDateTime acceptedAt,
        LocalDateTime createdAt) {

    public static OrderResponse from(OrderEntity order) {
        return new OrderResponse(
                order.getId(),
                order.getUserId(),
                order.getRestaurantId(),
                order.getCustomerName(),
                order.getItems(),
                order.getTotal(),
                order.getStatus(),
                order.getDeliveryAgentId(),
                order.getDeliveryAgentName(),
                order.getAcceptedAt(),
                order.getCreatedAt());
    }
}
