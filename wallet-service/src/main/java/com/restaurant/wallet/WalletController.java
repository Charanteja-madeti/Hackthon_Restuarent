package com.restaurant.wallet;

import com.restaurant.security.JwtPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WalletController {
    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping({"/api/wallet", "/api/account/wallet"})
    public WalletResponse getWallet(@AuthenticationPrincipal JwtPrincipal principal) {
        return walletService.getWallet(principal.subject());
    }

    @PostMapping({"/api/wallet/top-ups", "/api/account/wallet"})
    public ResponseEntity<WalletResponse> topUp(
            @Valid @RequestBody WalletTopUpRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        return ResponseEntity.ok(walletService.topUp(principal.subject(), request.amount()));
    }
}
