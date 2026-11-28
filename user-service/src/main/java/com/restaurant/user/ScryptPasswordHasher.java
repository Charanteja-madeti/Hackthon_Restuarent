package com.restaurant.user;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

import org.bouncycastle.crypto.generators.SCrypt;
import org.springframework.stereotype.Component;

@Component
public class ScryptPasswordHasher {
    private static final int SALT_BYTES = 16;
    private static final int KEY_BYTES = 64;

    private final SecureRandom secureRandom = new SecureRandom();

    public String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        secureRandom.nextBytes(salt);
        return HexFormat.of().formatHex(salt);
    }

    public String hash(String password, String saltHex) {
        byte[] salt = HexFormat.of().parseHex(saltHex);
        byte[] derivedKey = SCrypt.generate(
                password.getBytes(StandardCharsets.UTF_8),
                salt,
                1 << 14,
                8,
                1,
                KEY_BYTES);
        return HexFormat.of().formatHex(derivedKey);
    }

    public boolean matches(String password, String saltHex, String expectedHashHex) {
        try {
            byte[] expected = HexFormat.of().parseHex(expectedHashHex);
            byte[] actual = HexFormat.of().parseHex(hash(password, saltHex));
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
