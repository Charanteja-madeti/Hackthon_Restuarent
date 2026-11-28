package com.restaurant.payment;

import java.math.BigDecimal;
import java.util.UUID;

import com.restaurant.security.JwtPrincipal;
import com.restaurant.security.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {
    private final JdbcTemplate jdbcTemplate;

    public PaymentService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public PaymentAuthorizationResponse authorize(
            PaymentAuthorizationRequest request,
            JwtPrincipal principal) {
        OrderPaymentDetails order = jdbcTemplate.query(
                        "SELECT user_id, total FROM orders WHERE id = ?",
                        (resultSet, rowNumber) -> new OrderPaymentDetails(
                                resultSet.getString("user_id"),
                                resultSet.getBigDecimal("total")),
                        request.orderId())
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (!"admin".equals(principal.role()) && !principal.subject().equals(order.userId())) {
            throw new AccessDeniedException("You do not have permission to pay for this order.");
        }
        if (order.total().compareTo(request.amount()) != 0) {
            throw new IllegalArgumentException("Payment amount must match the order total.");
        }

        return new PaymentAuthorizationResponse(
                UUID.randomUUID().toString(),
                request.orderId(),
                request.amount(),
                request.currency(),
                "APPROVED",
                true);
    }

    private record OrderPaymentDetails(String userId, BigDecimal total) {
    }
}
