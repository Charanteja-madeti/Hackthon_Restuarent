package com.restaurant.wallet;

import java.math.BigDecimal;

import com.restaurant.security.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletService {
    private final WalletRepository walletRepository;
    private final JdbcTemplate jdbcTemplate;

    public WalletService(WalletRepository walletRepository, JdbcTemplate jdbcTemplate) {
        this.walletRepository = walletRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public WalletResponse getWallet(String userId) {
        return walletRepository.findById(userId)
                .map(WalletResponse::from)
                .orElseGet(() -> WalletResponse.empty(userId));
    }

    @Transactional
    public WalletResponse topUp(String userId, BigDecimal amount) {
        Integer userCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE id = ?",
                Integer.class,
                userId);
        if (userCount == null || userCount == 0) {
            throw new ResourceNotFoundException("User not found.");
        }

        WalletEntity wallet = walletRepository.findByUserIdForUpdate(userId).orElseGet(() -> {
            WalletEntity created = new WalletEntity();
            created.setUserId(userId);
            created.setBalance(BigDecimal.ZERO);
            return created;
        });
        BigDecimal updatedBalance = wallet.getBalance().add(amount);
        if (updatedBalance.precision() > 12 || updatedBalance.scale() > 2) {
            throw new IllegalArgumentException("Wallet balance exceeds the supported amount.");
        }
        wallet.setBalance(updatedBalance);
        return WalletResponse.from(walletRepository.saveAndFlush(wallet));
    }
}
