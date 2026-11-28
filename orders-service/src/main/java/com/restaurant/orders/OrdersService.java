package com.restaurant.orders;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurant.security.JwtPrincipal;
import com.restaurant.security.ResourceConflictException;
import com.restaurant.security.ResourceNotFoundException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrdersService {
    private static final List<String> VALID_STATUSES = List.of("current", "completed", "cancelled", "failed");

    private final OrderRepository orderRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public OrdersService(OrderRepository orderRepository, JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.orderRepository = orderRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getOrders(JwtPrincipal principal) {
        Sort sort = Sort.by(Sort.Direction.DESC, "createdAt");
        List<OrderEntity> orders = switch (principal.role()) {
            case "admin" -> orderRepository.findAll(sort);
            case "delivery_agent" -> orderRepository.findByDeliveryAgentId(principal.subject(), sort);
            default -> orderRepository.findByUserId(principal.subject(), sort);
        };
        return orders.stream().map(OrderResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public OrderEntity requireOrder(String id, JwtPrincipal principal) {
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        if (!canView(order, principal)) {
            throw new AccessDeniedException("You do not have permission to view this order.");
        }
        return order;
    }

    @Transactional
    public OrderEntity createOrder(CreateOrderRequest request, JwtPrincipal principal) {
        if (request.restaurantId() != null && !request.restaurantId().isBlank()
                && !exists("SELECT COUNT(*) FROM restaurants WHERE id = ?", request.restaurantId())) {
            throw new IllegalArgumentException("Restaurant not found.");
        }

        BigDecimal total = BigDecimal.ZERO;
        List<Map<String, Object>> itemSnapshots = new ArrayList<>();
        for (OrderItemRequest itemRequest : request.items()) {
            Map<String, Object> menuItem = menuItem(itemRequest.id());
            BigDecimal price = (BigDecimal) menuItem.get("price");
            total = total.add(price.multiply(BigDecimal.valueOf(itemRequest.quantity())));

            Map<String, Object> snapshot = new java.util.LinkedHashMap<>();
            snapshot.put("id", menuItem.get("id"));
            snapshot.put("name", menuItem.get("name"));
            snapshot.put("description", menuItem.get("description"));
            snapshot.put("price", price);
            snapshot.put("category", menuItem.get("category"));
            snapshot.put("quantity", itemRequest.quantity());
            itemSnapshots.add(snapshot);
        }
        if (total.precision() > 12 || total.scale() > 2) {
            throw new IllegalArgumentException("Order total exceeds the supported amount.");
        }

        OrderEntity order = new OrderEntity();
        order.setUserId(principal.subject());
        order.setRestaurantId(request.restaurantId() == null || request.restaurantId().isBlank()
                ? null
                : request.restaurantId());
        order.setCustomerName(request.customerName().trim());
        order.setItems(objectMapper.valueToTree(itemSnapshots));
        order.setTotal(total);
        order.setStatus("current");
        return orderRepository.save(order);
    }

    @Transactional
    public OrderEntity updateStatus(String id, String status, JwtPrincipal principal) {
        if (!VALID_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Invalid order status.");
        }
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        if ("admin".equals(principal.role())) {
            order.setStatus(status);
        } else if ("user".equals(principal.role())
                && principal.subject().equals(order.getUserId())
                && "current".equals(order.getStatus())
                && "cancelled".equals(status)) {
            order.setStatus(status);
        } else if ("delivery_agent".equals(principal.role())
                && principal.subject().equals(order.getDeliveryAgentId())
                && "current".equals(order.getStatus())
                && "completed".equals(status)) {
            order.setStatus(status);
        } else {
            throw new AccessDeniedException("You cannot change this order status.");
        }
        return orderRepository.save(order);
    }

    @Transactional
    public void deleteOrder(String id) {
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        orderRepository.delete(order);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getAvailableOrders() {
        return orderRepository.findByStatusAndDeliveryAgentIdIsNull(
                        "current", Sort.by(Sort.Direction.ASC, "createdAt"))
                .stream().map(OrderResponse::from).toList();
    }

    @Transactional
    public OrderEntity acceptOrder(String id, JwtPrincipal principal) {
        OrderEntity order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        if (!"current".equals(order.getStatus()) || order.getDeliveryAgentId() != null) {
            throw new ResourceConflictException("This order is already assigned or unavailable.");
        }

        String agentName;
        try {
            agentName = jdbcTemplate.queryForObject(
                    "SELECT name FROM users WHERE id = ? AND role = 'delivery_agent' AND approval_status = 'approved'",
                    String.class,
                    principal.subject());
        } catch (EmptyResultDataAccessException exception) {
            throw new AccessDeniedException("Approved delivery agent account required.");
        }
        if (agentName == null) {
            throw new AccessDeniedException("Approved delivery agent account required.");
        }
        order.setDeliveryAgentId(principal.subject());
        order.setDeliveryAgentName(agentName);
        order.setAcceptedAt(LocalDateTime.now());
        return orderRepository.save(order);
    }

    private boolean canView(OrderEntity order, JwtPrincipal principal) {
        return "admin".equals(principal.role())
                || principal.subject().equals(order.getUserId())
                || ("delivery_agent".equals(principal.role())
                    && principal.subject().equals(order.getDeliveryAgentId()));
    }

    private boolean exists(String sql, String id) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, id);
        return count != null && count > 0;
    }

    private Map<String, Object> menuItem(Integer id) {
        try {
            return jdbcTemplate.queryForMap(
                    "SELECT id, name, description, price, category FROM menu_items WHERE id = ?",
                    id);
        } catch (EmptyResultDataAccessException exception) {
            throw new ResourceNotFoundException("Menu item " + id + " not found.");
        }
    }
}
