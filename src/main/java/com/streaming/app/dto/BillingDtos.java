package com.streaming.app.dto;

import jakarta.validation.constraints.NotBlank;

public final class BillingDtos {

    private BillingDtos() {
    }

    public record CheckoutRequest(@NotBlank String plan) {
    }

    /** Everything the frontend needs to open Razorpay Checkout. */
    public record CheckoutResponse(String subscriptionId, String keyId, String plan) {
    }

    /** Fields Razorpay Checkout hands to the success handler. */
    public record VerifyRequest(
            @NotBlank String razorpayPaymentId,
            @NotBlank String razorpaySubscriptionId,
            @NotBlank String razorpaySignature) {
    }

    public record BillingStatus(
            String plan,
            String subscriptionId,
            String subscriptionStatus,
            boolean paymentsConfigured) {
    }
}
