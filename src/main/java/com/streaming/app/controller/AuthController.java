package com.streaming.app.controller;

import com.streaming.app.dto.AuthDtos.AuthResponse;
import com.streaming.app.dto.AuthDtos.LoginRequest;
import com.streaming.app.dto.AuthDtos.RegisterRequest;
import com.streaming.app.dto.AuthDtos.UserResponse;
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
}
