package com.restaurant.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScryptPasswordHasherTest {
    private static final String SALT = "00112233445566778899aabbccddeeff";
    private static final String NODE_SCRYPT_HASH =
            "47cc9f5ee49cc18a7a7ccab0cfad661f7e782a0f2abc0343b99fc47a47777dd75d57bae9a4c94f2c5c2ce4e6ddb7d27a498f4402dd3888fc3c5150cf2c1fdc5d";

    private final ScryptPasswordHasher hasher = new ScryptPasswordHasher();

    @Test
    void preservesCompatibilityWithExistingNodePasswordHashes() {
        assertEquals(NODE_SCRYPT_HASH, hasher.hash("restaurant-test-password", SALT));
        assertTrue(hasher.matches("restaurant-test-password", SALT, NODE_SCRYPT_HASH));
        assertFalse(hasher.matches("incorrect-password", SALT, NODE_SCRYPT_HASH));
    }
}
