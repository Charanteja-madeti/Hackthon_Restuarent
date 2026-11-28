package com.restaurant.user;

import java.util.List;

import com.restaurant.security.JwtPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

@RestController
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping({"/api/auth/me", "/api/users/me"})
    public UserResponse getCurrentUser(@AuthenticationPrincipal JwtPrincipal principal) {
        if ("admin".equals(principal.role()) && "admin".equals(principal.subject())) {
            return new UserResponse("admin", "Administrator", "", "admin", null, "", "", null);
        }
        return UserResponse.from(userService.requireById(principal.subject()));
    }

    @GetMapping("/api/admin/users")
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserResponse> listUsers() {
        return userService.listUsers();
    }

    @GetMapping("/api/admin/users/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse getUser(@PathVariable String id) {
        return UserResponse.from(userService.requireById(id));
    }

    @PatchMapping({"/api/users/me", "/api/account/profile"})
    public UserResponse updateCurrentUser(
            @AuthenticationPrincipal JwtPrincipal principal,
            @Valid @RequestBody ProfileUpdateRequest request) {
        return UserResponse.from(userService.updateProfile(principal.subject(), request));
    }

    @PatchMapping("/api/admin/delivery-agents/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse updateAgentApproval(
            @PathVariable String id,
            @Valid @RequestBody AgentApprovalRequest request) {
        return UserResponse.from(userService.updateAgentApproval(id, request.status()));
    }

    @DeleteMapping({"/api/users/me", "/api/account"})
    public ResponseEntity<Void> deleteCurrentUser(@AuthenticationPrincipal JwtPrincipal principal) {
        if (!"user".equals(principal.role())) {
            throw new AccessDeniedException("Only a user can delete this account.");
        }
        userService.delete(principal.subject());
        return ResponseEntity.noContent().build();
    }
}
