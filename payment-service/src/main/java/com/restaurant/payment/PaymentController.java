package com.restaurant.payment;

import com.restaurant.security.JwtPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {
    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/api/payments/authorize")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentAuthorizationResponse authorize(
            @Valid @RequestBody PaymentAuthorizationRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return paymentService.authorize(request, principal);
    }
}
