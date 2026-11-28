package com.restaurant.orders;

import java.net.URI;
import java.util.List;
import java.util.Map;

import com.restaurant.security.JwtPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class OrdersController {
    private final OrdersService ordersService;

    public OrdersController(OrdersService ordersService) {
        this.ordersService = ordersService;
    }

    @GetMapping("/orders")
    public List<OrderResponse> getOrders(@AuthenticationPrincipal JwtPrincipal principal) {
        return ordersService.getOrders(principal);
    }

    @GetMapping("/orders/{id}")
    public OrderResponse getOrder(
            @PathVariable String id,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return OrderResponse.from(ordersService.requireOrder(id, principal));
    }

    @PostMapping("/orders")
    public ResponseEntity<OrderResponse> createOrder(
            @Valid @RequestBody CreateOrderRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        OrderEntity order = ordersService.createOrder(request, principal);
        return ResponseEntity.created(URI.create("/api/orders/" + order.getId()))
                .body(OrderResponse.from(order));
    }

    @PatchMapping({"/orders/{id}", "/admin/orders/{id}"})
    public OrderResponse updateOrderStatus(
            @PathVariable String id,
            @Valid @RequestBody OrderStatusRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return OrderResponse.from(ordersService.updateStatus(id, request.status(), principal));
    }

    @DeleteMapping("/orders/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteOrder(@PathVariable String id) {
        ordersService.deleteOrder(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/agent/dashboard")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public Map<String, List<OrderResponse>> getAgentDashboard(
            @AuthenticationPrincipal JwtPrincipal principal) {
        List<OrderResponse> myOrders = ordersService.getOrders(principal);
        return Map.of("availableOrders", ordersService.getAvailableOrders(), "myOrders", myOrders);
    }

    @PatchMapping("/agent/orders/{id}/accept")
    @PreAuthorize("hasRole('DELIVERY_AGENT')")
    public OrderResponse acceptOrder(
            @PathVariable String id,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return OrderResponse.from(ordersService.acceptOrder(id, principal));
    }
}
