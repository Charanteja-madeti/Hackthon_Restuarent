package com.restaurant.payment;

import java.math.BigDecimal;

public record PaymentAuthorizationResponse(
        String transactionId,
        String orderId,
        BigDecimal amount,
        String currency,
        String status,
        boolean sandbox) {
}
