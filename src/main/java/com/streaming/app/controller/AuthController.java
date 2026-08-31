package com.streaming.app.controller;

import com.streaming.app.dto.AuthDtos.AuthResponse;
import com.streaming.app.dto.AuthDtos.ForgotPasswordRequest;
import com.streaming.app.dto.AuthDtos.LoginRequest;
import com.streaming.app.dto.AuthDtos.RegisterRequest;
import com.streaming.app.dto.AuthDtos.ResetPasswordRequest;
import com.streaming.app.dto.AuthDtos.UserResponse;
import com.streaming.app.dto.AuthDtos.VerifyEmailRequest;
import com.streaming.app.security.CurrentUser;
import com.streaming.app.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> me() {
        return ResponseEntity.ok(AuthService.toResponse(CurrentUser.require()));
    }

    /** Public: consumes the token from the verification email. */
    @PostMapping("/verify-email")
    public ResponseEntity<java.util.Map<String, String>> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authService.verifyEmail(request.token());
        return ResponseEntity.ok(java.util.Map.of("message", "Email verified"));
    }

    /** Requires a session (the path is permitAll, but CurrentUser enforces auth). */
    @PostMapping("/resend-verification")
    public ResponseEntity<java.util.Map<String, String>> resendVerification() {
        authService.resendVerification(CurrentUser.require());
        return ResponseEntity.ok(java.util.Map.of("message", "Verification email sent"));
    }

    /** Public: always 200, whether or not the account exists (no enumeration). */
    @PostMapping("/forgot-password")
    public ResponseEntity<java.util.Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request.email());
        return ResponseEntity.ok(java.util.Map.of(
                "message", "If an account exists for that email, a reset link is on its way"));
    }

    /** Public: consumes the reset token and returns a fresh signed-in session. */
    @PostMapping("/reset-password")
    public ResponseEntity<AuthResponse> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return ResponseEntity.ok(authService.resetPassword(request.token(), request.newPassword()));
    }
}
