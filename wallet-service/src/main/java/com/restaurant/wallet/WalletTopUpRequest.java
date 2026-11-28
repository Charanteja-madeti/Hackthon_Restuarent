package com.restaurant.wallet;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record WalletTopUpRequest(
        @NotNull @Positive @DecimalMax("100000.00") @Digits(integer = 10, fraction = 2) BigDecimal amount) {
}
