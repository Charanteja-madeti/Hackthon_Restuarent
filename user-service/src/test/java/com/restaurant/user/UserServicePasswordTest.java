package com.restaurant.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.restaurant.security.AuthenticationFailedException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class UserServicePasswordTest {
    private static final String LEGACY_SALT = "00112233445566778899aabbccddeeff";
    private static final String LEGACY_SCRYPT_HASH =
            "47cc9f5ee49cc18a7a7ccab0cfad661f7e782a0f2abc0343b99fc47a47777dd75d57bae9a4c94f2c5c2ce4e6ddb7d27a498f4402dd3888fc3c5150cf2c1fdc5d";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final UserService userService = new UserService(
            userRepository,
            jdbcTemplate,
            passwordEncoder,
            new ScryptPasswordHasher(),
            "",
            "");

    @Test
    void signupStoresBcryptHashAndCreatesWalletInConfiguredDatabase() {
        when(userRepository.existsByEmailIgnoreCase("person@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity user = invocation.getArgument(0);
            user.setId(UUID.randomUUID().toString());
            return user;
        });

        UserEntity user = userService.register(
                new SignupRequest("  Test User  ", " Person@Example.com ", "restaurant-test-password"));

        assertTrue(user.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches("restaurant-test-password", user.getPasswordHash()));
        assertNotEquals("restaurant-test-password", user.getPasswordHash());
        assertNull(user.getSalt());
        assertEquals("person@example.com", user.getEmail());
        verify(jdbcTemplate).update("INSERT INTO user_wallets (user_id, balance) VALUES (?, 0)", user.getId());
    }

    @Test
    void signinAcceptsBcryptHashAndUpdatesLastSeen() {
        UserEntity user = new UserEntity();
        user.setEmail("person@example.com");
        user.setRole("user");
        user.setPasswordHash(passwordEncoder.encode("restaurant-test-password"));
        when(userRepository.findByEmailIgnoreCase("person@example.com")).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        UserEntity authenticated = userService.authenticate(
                new SigninRequest("person@example.com", "restaurant-test-password"));

        assertNotNull(authenticated.getLastSeen());
        verify(userRepository).save(user);
    }

    @Test
    void signinRejectsIncorrectPassword() {
        UserEntity user = new UserEntity();
        user.setEmail("person@example.com");
        user.setPasswordHash(passwordEncoder.encode("correct-password"));
        when(userRepository.findByEmailIgnoreCase("person@example.com")).thenReturn(Optional.of(user));

        assertThrows(AuthenticationFailedException.class, () ->
                userService.authenticate(new SigninRequest("person@example.com", "incorrect-password")));
        verify(userRepository, never()).save(any(UserEntity.class));
    }

    @Test
    void signinUpgradesLegacyScryptHashToBcrypt() {
        UserEntity user = new UserEntity();
        user.setEmail("person@example.com");
        user.setRole("user");
        user.setSalt(LEGACY_SALT);
        user.setPasswordHash(LEGACY_SCRYPT_HASH);
        when(userRepository.findByEmailIgnoreCase("person@example.com")).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        userService.authenticate(new SigninRequest("person@example.com", "restaurant-test-password"));

        assertNull(user.getSalt());
        assertTrue(user.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches("restaurant-test-password", user.getPasswordHash()));
        verify(userRepository).save(user);
    }

    @Test
    void signupRejectsPasswordsBeyondBcryptByteLimit() {
        assertThrows(IllegalArgumentException.class, () -> userService.register(
                new SignupRequest("Test User", "person@example.com", "a".repeat(73))));
    }
}
