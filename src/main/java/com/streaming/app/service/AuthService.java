package com.streaming.app.service;

import com.streaming.app.dto.AuthDtos.AuthResponse;
import com.streaming.app.dto.AuthDtos.LoginRequest;
import com.streaming.app.dto.AuthDtos.RegisterRequest;
import com.streaming.app.dto.AuthDtos.UserResponse;
import com.streaming.app.model.Plan;
import com.streaming.app.model.User;
import com.streaming.app.repository.UserRepository;
import com.streaming.app.security.ApiKeyHasher;
import com.streaming.app.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final EmailService emailService;

    /** Base URL of the deployed frontend, used to build links in emails. */
    @Value("${app.frontend-url:https://www.fluxmedia.in}")
    private String frontendUrl;

    public AuthResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }

        User user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName().trim())
                .plan(Plan.FREE)
                .enabled(true)
                .emailVerified(false)
                .createdAt(LocalDateTime.now())
                .build();
        user = userRepository.save(user);

        // Best-effort: a mail outage must not block signup; the console offers resend.
        try {
            issueVerificationEmail(user);
        } catch (Exception e) {
            System.err.println("[AuthService] Verification email failed for " + email + ": " + e.getMessage());
        }

        return new AuthResponse(jwtService.generateToken(user), toResponse(user));
    }

    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(request.email().trim())
                .filter(User::isEnabled)
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        return new AuthResponse(jwtService.generateToken(user), toResponse(user));
    }

    // ------------------------------------------------------------------
    // Email verification
    // ------------------------------------------------------------------

    /** Regenerates the token and re-sends the verification email (throws if mail fails). */
    public void resendVerification(User user) {
        if (user.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already verified");
        }
        try {
            issueVerificationEmail(user);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            System.err.println("[AuthService] Resend verification failed for " + user.getEmail()
                    + ": " + e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Couldn't send the email right now. Please try again later.");
        }
    }

    public void verifyEmail(String token) {
        User user = userRepository.findByVerificationTokenHash(ApiKeyHasher.sha256Hex(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "This verification link is invalid or was already used"));

        if (user.getVerificationTokenExpiresAt() == null
                || user.getVerificationTokenExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "This verification link has expired. Sign in and request a new one.");
        }

        user.setEmailVerified(true);
        user.setVerificationTokenHash(null);
        user.setVerificationTokenExpiresAt(null);
        userRepository.save(user);
        System.out.println("[AuthService] Email verified for user " + user.getId());
    }

    private void issueVerificationEmail(User user) {
        String token = newToken();
        user.setVerificationTokenHash(ApiKeyHasher.sha256Hex(token));
        user.setVerificationTokenExpiresAt(LocalDateTime.now().plusHours(24));
        userRepository.save(user);

        String link = frontendUrl.replaceAll("/$", "") + "/verify-email?token=" + token;
        emailService.sendVerificationEmail(user.getEmail(), user.getFullName(), link);
    }

    // ------------------------------------------------------------------
    // Password reset
    // ------------------------------------------------------------------

    /** Always succeeds from the caller's perspective — no account enumeration. */
    public void forgotPassword(String email) {
        userRepository.findByEmailIgnoreCase(email.trim())
                .filter(User::isEnabled)
                .ifPresent(user -> {
                    try {
                        String token = newToken();
                        user.setResetTokenHash(ApiKeyHasher.sha256Hex(token));
                        user.setResetTokenExpiresAt(LocalDateTime.now().plusHours(1));
                        userRepository.save(user);

                        String link = frontendUrl.replaceAll("/$", "") + "/reset-password?token=" + token;
                        emailService.sendPasswordResetEmail(user.getEmail(), user.getFullName(), link);
                    } catch (Exception e) {
                        System.err.println("[AuthService] Password reset email failed for " + email
                                + ": " + e.getMessage());
                    }
                });
    }

    /** Resets the password and signs the user in (returns a fresh session). */
    public AuthResponse resetPassword(String token, String newPassword) {
        User user = userRepository.findByResetTokenHash(ApiKeyHasher.sha256Hex(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "This reset link is invalid or was already used"));

        if (user.getResetTokenExpiresAt() == null
                || user.getResetTokenExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "This reset link has expired. Request a new one.");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setResetTokenHash(null);
        user.setResetTokenExpiresAt(null);
        // Completing a reset proves mailbox ownership
        user.setEmailVerified(true);
        user.setVerificationTokenHash(null);
        user.setVerificationTokenExpiresAt(null);
        user = userRepository.save(user);
        System.out.println("[AuthService] Password reset for user " + user.getId());

        return new AuthResponse(jwtService.generateToken(user), toResponse(user));
    }

    // ------------------------------------------------------------------

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(),
                user.getPlan().name(), user.isEmailVerified());
    }
}
