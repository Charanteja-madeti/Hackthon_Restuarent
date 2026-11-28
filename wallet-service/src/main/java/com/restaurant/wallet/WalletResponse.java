package com.restaurant.wallet;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WalletResponse(String userId, BigDecimal balance, LocalDateTime updatedAt) {
    public static WalletResponse from(WalletEntity wallet) {
        return new WalletResponse(wallet.getUserId(), wallet.getBalance(), wallet.getUpdatedAt());
    }

    public static WalletResponse empty(String userId) {
        return new WalletResponse(userId, BigDecimal.ZERO, null);
    }
}
