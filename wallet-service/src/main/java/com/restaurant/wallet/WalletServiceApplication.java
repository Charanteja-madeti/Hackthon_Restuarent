package com.restaurant.wallet;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import com.restaurant.security.ApiSecurityConfiguration;

@SpringBootApplication
@Import(ApiSecurityConfiguration.class)
public class WalletServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(WalletServiceApplication.class, args);
    }
}
