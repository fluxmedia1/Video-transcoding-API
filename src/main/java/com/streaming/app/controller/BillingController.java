package com.streaming.app.controller;

import com.streaming.app.dto.BillingDtos.BillingStatus;
import com.streaming.app.dto.BillingDtos.CheckoutRequest;
import com.streaming.app.dto.BillingDtos.CheckoutResponse;
import com.streaming.app.dto.BillingDtos.VerifyRequest;
import com.streaming.app.security.CurrentUser;
import com.streaming.app.service.BillingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService billingService;

    @GetMapping("/status")
    public ResponseEntity<BillingStatus> status() {
        return ResponseEntity.ok(billingService.status(CurrentUser.require()));
    }

    /** Creates a Razorpay subscription and returns what the checkout modal needs. */
    @PostMapping("/checkout")
    public ResponseEntity<CheckoutResponse> checkout(@Valid @RequestBody CheckoutRequest request) {
        return ResponseEntity.ok(billingService.checkout(CurrentUser.require(), request.plan()));
    }

    /** Verifies the checkout success signature and activates the plan immediately. */
    @PostMapping("/verify")
    public ResponseEntity<BillingStatus> verify(@Valid @RequestBody VerifyRequest request) {
        return ResponseEntity.ok(billingService.verify(CurrentUser.require(), request));
    }

    /** Schedules a downgrade to FREE at the end of the current billing cycle. */
    @PostMapping("/cancel")
    public ResponseEntity<BillingStatus> cancel() {
        return ResponseEntity.ok(billingService.cancel(CurrentUser.require()));
    }

    /**
     * Razorpay webhook — unauthenticated; the X-Razorpay-Signature HMAC over the
     * raw body is the authentication. Always 200s on handled/ignored events so
     * Razorpay doesn't retry forever.
     */
    @PostMapping("/webhook")
    public ResponseEntity<String> webhook(@RequestBody String rawBody,
                                          @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        billingService.handleWebhook(rawBody, signature);
        return ResponseEntity.ok("ok");
    }
}
