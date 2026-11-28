package com.restaurant.user;

import java.net.URI;
import java.util.Map;

import com.restaurant.security.AuthenticationFailedException;
import com.restaurant.security.JwtPrincipal;
import com.restaurant.security.JwtTokenService;
import com.restaurant.security.TokenRevocationStore;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserService userService;
    private final JwtTokenService tokenService;
    private final TokenRevocationStore revocationStore;

    public AuthController(UserService userService, JwtTokenService tokenService, TokenRevocationStore revocationStore) {
        this.userService = userService;
        this.tokenService = tokenService;
        this.revocationStore = revocationStore;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
        tokenService.validateConfiguration();
        UserEntity user = userService.register(request);
        JwtTokenService.IssuedToken token = tokenService.issue(user.getId(), user.getRole());
        return ResponseEntity.created(URI.create("/api/users/" + user.getId()))
                .body(new AuthResponse(token.value(), token.expiresAt(), UserResponse.from(user)));
    }

    @PostMapping("/signin")
    public ResponseEntity<AuthResponse> signin(@Valid @RequestBody SigninRequest request) {
        tokenService.validateConfiguration();
        UserEntity user = userService.authenticate(request);
        JwtTokenService.IssuedToken token = tokenService.issue(user.getId(), user.getRole());
        return ResponseEntity.ok(new AuthResponse(token.value(), token.expiresAt(), UserResponse.from(user)));
    }

    @PostMapping("/agent/signup")
    public ResponseEntity<UserResponse> agentSignup(@Valid @RequestBody SignupRequest request) {
        UserEntity user = userService.registerAgent(request);
        return ResponseEntity.created(URI.create("/api/admin/delivery-agents/" + user.getId()))
                .body(UserResponse.from(user));
    }

    @PostMapping("/agent/signin")
    public ResponseEntity<AuthResponse> agentSignin(@Valid @RequestBody SigninRequest request) {
        tokenService.validateConfiguration();
        UserEntity user = userService.authenticate(request);
        if (!"delivery_agent".equals(user.getRole())) {
            throw new AuthenticationFailedException("Email or password is incorrect.");
        }
        JwtTokenService.IssuedToken token = tokenService.issue(user.getId(), user.getRole());
        return ResponseEntity.ok(new AuthResponse(token.value(), token.expiresAt(), UserResponse.from(user)));
    }

    @PostMapping("/admin/signin")
    public ResponseEntity<AuthResponse> adminSignin(@Valid @RequestBody SigninRequest request) {
        tokenService.validateConfiguration();
        if (!userService.adminCredentialsMatch(request.email(), request.password())) {
            throw new AuthenticationFailedException("Admin email or password is incorrect.");
        }
        JwtTokenService.IssuedToken token = tokenService.issue("admin", "admin");
        UserResponse admin = new UserResponse("admin", "Administrator", request.email().trim(), "admin", null, "", "", null);
        return ResponseEntity.ok(new AuthResponse(token.value(), token.expiresAt(), admin));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(@AuthenticationPrincipal JwtPrincipal principal) {
        revocationStore.revoke(principal);
        return ResponseEntity.ok(Map.of("message", "Signed out."));
    }
}
