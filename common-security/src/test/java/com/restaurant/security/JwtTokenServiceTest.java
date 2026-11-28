package com.restaurant.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class JwtTokenServiceTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void signsAndVerifiesBearerClaims() {
        TokenRevocationStore revocations = mock(TokenRevocationStore.class);
        when(revocations.isRevoked(anyString())).thenReturn(false);
        JwtTokenService service = new JwtTokenService(SECRET, new ObjectMapper(), revocations);

        JwtTokenService.IssuedToken issued = service.issue("user-123", "user");
        JwtPrincipal principal = service.verify(issued.value()).orElseThrow();

        assertEquals("user-123", principal.subject());
        assertEquals("user", principal.role());
        String[] parts = issued.value().split("\\.");
        parts[1] = (parts[1].charAt(0) == 'A' ? "B" : "A") + parts[1].substring(1);
        assertFalse(service.verify(String.join(".", parts)).isPresent());
    }

    @Test
    void rejectsExpiredOrRevokedTokens() {
        TokenRevocationStore revocations = mock(TokenRevocationStore.class);
        when(revocations.isRevoked(anyString())).thenReturn(true);
        JwtTokenService service = new JwtTokenService(SECRET, new ObjectMapper(), revocations);

        assertFalse(service.verify(service.issue("user-123", "user").value()).isPresent());
    }

    @Test
    void refusesToSignWithShortSecrets() {
        JwtTokenService service = new JwtTokenService("short", new ObjectMapper(), mock(TokenRevocationStore.class));

        assertThrows(ServiceUnavailableException.class, () -> service.issue("user-123", "user"));
    }
}
