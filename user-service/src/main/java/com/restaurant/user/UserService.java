package com.restaurant.user;

import java.util.List;
import java.util.Locale;

import com.restaurant.security.AuthenticationFailedException;
import com.restaurant.security.ResourceConflictException;
import com.restaurant.security.ResourceNotFoundException;
import com.restaurant.security.ServiceUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ScryptPasswordHasher passwordHasher;
    private final String adminEmail;
    private final String adminPassword;

    public UserService(
            UserRepository userRepository,
            JdbcTemplate jdbcTemplate,
            ScryptPasswordHasher passwordHasher,
            @Value("${ADMIN_EMAIL:}") String adminEmail,
            @Value("${ADMIN_PASSWORD:}") String adminPassword) {
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordHasher = passwordHasher;
        this.adminEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
        this.adminPassword = adminPassword;
    }

    @Transactional
    public UserEntity register(SignupRequest request) {
        return createUser(request, "user", null);
    }

    @Transactional
    public UserEntity registerAgent(SignupRequest request) {
        return createUser(request, "delivery_agent", "pending");
    }

    private UserEntity createUser(SignupRequest request, String role, String approvalStatus) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ResourceConflictException("An account with that email already exists.");
        }

        UserEntity user = new UserEntity();
        user.setName(request.name().trim());
        user.setEmail(email);
        user.setRole(role);
        user.setApprovalStatus(approvalStatus);
        user.setAuthProvider("password");
        user.setPhone("");
        user.setLocation("");
        String salt = passwordHasher.newSalt();
        user.setSalt(salt);
        user.setPasswordHash(passwordHasher.hash(request.password(), salt));
        UserEntity saved = userRepository.saveAndFlush(user);
        jdbcTemplate.update(
                "INSERT INTO user_wallets (user_id, balance) VALUES (?, 0)",
                saved.getId());
        return saved;
    }

    @Transactional
    public UserEntity authenticate(SigninRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        UserEntity user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new AuthenticationFailedException("Email or password is incorrect."));

        if (user.getSalt() == null || user.getPasswordHash() == null
                || !passwordHasher.matches(request.password(), user.getSalt(), user.getPasswordHash())) {
            throw new AuthenticationFailedException("Email or password is incorrect.");
        }
        if ("delivery_agent".equals(user.getRole()) && !"approved".equals(user.getApprovalStatus())) {
            throw new AccessDeniedException("Your delivery agent account is not approved.");
        }
        user.setLastSeen(java.time.LocalDateTime.now());
        return userRepository.save(user);
    }

    public UserEntity requireById(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
    }

    public List<UserResponse> listUsers() {
        return userRepository.findAll().stream().map(UserResponse::from).toList();
    }

    @Transactional
    public UserEntity updateProfile(String id, ProfileUpdateRequest request) {
        UserEntity user = requireById(id);
        if (request.phone() != null) {
            user.setPhone(request.phone().trim());
        }
        if (request.location() != null) {
            user.setLocation(request.location().trim());
        }
        return userRepository.save(user);
    }

    @Transactional
    public void delete(String id) {
        UserEntity user = requireById(id);
        userRepository.delete(user);
    }

    @Transactional
    public UserEntity updateAgentApproval(String id, String status) {
        UserEntity user = requireById(id);
        if (!"delivery_agent".equals(user.getRole())) {
            throw new ResourceNotFoundException("Delivery agent not found.");
        }
        user.setApprovalStatus(status);
        return userRepository.save(user);
    }

    public boolean adminCredentialsMatch(String email, String password) {
        if (adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
            throw new ServiceUnavailableException("Set ADMIN_EMAIL and ADMIN_PASSWORD to enable admin sign-in.");
        }
        return adminEmail.equals(email.trim().toLowerCase(Locale.ROOT))
                && constantTimeEquals(adminPassword, password);
    }

    private boolean constantTimeEquals(String expected, String supplied) {
        if (expected == null || supplied == null) {
            return false;
        }
        byte[] expectedBytes = expected.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] suppliedBytes = supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return java.security.MessageDigest.isEqual(expectedBytes, suppliedBytes);
    }
}
