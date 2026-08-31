package com.streaming.app.controller;

import com.streaming.app.dto.AccountDtos.ApiKeyResponse;
import com.streaming.app.dto.AccountDtos.CreateApiKeyRequest;
import com.streaming.app.dto.AccountDtos.UsageResponse;
import com.streaming.app.security.CurrentUser;
import com.streaming.app.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    @GetMapping("/usage")
    public ResponseEntity<UsageResponse> usage() {
        return ResponseEntity.ok(accountService.getUsage(CurrentUser.require()));
    }

    @GetMapping("/api-keys")
    public ResponseEntity<List<ApiKeyResponse>> listApiKeys() {
        return ResponseEntity.ok(accountService.listApiKeys(CurrentUser.require()));
    }

    @PostMapping("/api-keys")
    public ResponseEntity<ApiKeyResponse> createApiKey(@Valid @RequestBody CreateApiKeyRequest request) {
        return ResponseEntity.ok(accountService.createApiKey(CurrentUser.require(), request.name()));
    }

    @DeleteMapping("/api-keys/{id}")
    public ResponseEntity<Void> revokeApiKey(@PathVariable Long id) {
        accountService.revokeApiKey(CurrentUser.require(), id);
        return ResponseEntity.noContent().build();
    }

    // Plan changes go through /api/billing (Razorpay checkout / cancel) — there is
    // deliberately no direct plan-set endpoint anymore.
}
