package com.streaming.app.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.streaming.app.dto.BillingDtos.BillingStatus;
import com.streaming.app.dto.BillingDtos.CheckoutResponse;
import com.streaming.app.dto.BillingDtos.VerifyRequest;
import com.streaming.app.model.Plan;
import com.streaming.app.model.User;
import com.streaming.app.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;

@Service
public class BillingService {

    private final RazorpayGateway gateway;
    private final UserRepository userRepository;
    private final ObjectMapper mapper = new ObjectMapper();

    private final String creatorPlanId;
    private final String scalePlanId;
    private final String keySecret;
    private final String webhookSecret;

    public BillingService(RazorpayGateway gateway,
                          UserRepository userRepository,
                          @Value("${razorpay.plan-id.creator:}") String creatorPlanId,
                          @Value("${razorpay.plan-id.scale:}") String scalePlanId,
                          @Value("${razorpay.key-secret:}") String keySecret,
                          @Value("${razorpay.webhook-secret:}") String webhookSecret) {
        this.gateway = gateway;
        this.userRepository = userRepository;
        this.creatorPlanId = creatorPlanId;
        this.scalePlanId = scalePlanId;
        this.keySecret = keySecret;
        this.webhookSecret = webhookSecret;
    }

    // ------------------------------------------------------------------
    // Checkout / verify / cancel (called by the signed-in owner)
    // ------------------------------------------------------------------

    public CheckoutResponse checkout(User user, String planName) {
        Plan plan = parsePaidPlan(planName);
        if (user.getPlan() == plan) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already on this plan");
        }

        String razorpayPlanId = razorpayPlanIdFor(plan);
        String subscriptionId = gateway.createSubscription(razorpayPlanId, Map.of(
                "userId", user.getId().toString(),
                "plan", plan.name()));

        user.setPendingSubscriptionId(subscriptionId);
        user.setPendingPlan(plan);
        userRepository.save(user);

        System.out.println("[BillingService] Checkout created for user " + user.getId()
                + ": " + subscriptionId + " → " + plan);
        return new CheckoutResponse(subscriptionId, gateway.getKeyId(), plan.name());
    }

    /**
     * Verifies the signature Razorpay Checkout returns on success and activates
     * the plan immediately (the webhook remains the source of truth for the
     * rest of the subscription lifecycle).
     */
    public BillingStatus verify(User user, VerifyRequest request) {
        if (!request.razorpaySubscriptionId().equals(user.getPendingSubscriptionId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown subscription for this account");
        }
        // Checkout signature = HMAC_SHA256(payment_id + "|" + subscription_id, key_secret)
        String expected = hmacSha256Hex(
                request.razorpayPaymentId() + "|" + request.razorpaySubscriptionId(), keySecret);
        if (!constantTimeEquals(expected, request.razorpaySignature())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment signature verification failed");
        }

        activate(user, user.getPendingPlan(), request.razorpaySubscriptionId(), "active");
        return status(user);
    }

    /** Downgrade: cancels at cycle end, so the paid plan survives until the period ends. */
    public BillingStatus cancel(User user) {
        if (user.getRazorpaySubscriptionId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No active subscription to cancel");
        }
        gateway.cancelSubscription(user.getRazorpaySubscriptionId(), true);
        user.setSubscriptionStatus("cancel_scheduled");
        userRepository.save(user);
        System.out.println("[BillingService] Cancellation scheduled for user " + user.getId());
        return status(user);
    }

    public BillingStatus status(User user) {
        return new BillingStatus(
                user.getPlan().name(),
                user.getRazorpaySubscriptionId(),
                user.getSubscriptionStatus(),
                gateway.isConfigured());
    }

    // ------------------------------------------------------------------
    // Webhook (unauthenticated endpoint; HMAC of the raw body is the auth)
    // ------------------------------------------------------------------

    public void handleWebhook(String rawBody, String signature) {
        if (webhookSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Webhook secret not configured");
        }
        if (signature == null
                || !constantTimeEquals(hmacSha256Hex(rawBody, webhookSecret), signature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
        }

        JsonNode event;
        try {
            event = mapper.readTree(rawBody);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed webhook payload");
        }

        String eventName = event.path("event").asText("");
        JsonNode subscription = event.path("payload").path("subscription").path("entity");
        String subscriptionId = subscription.path("id").asText("");
        System.out.println("[BillingService] Webhook: " + eventName + " for " + subscriptionId);
        if (subscriptionId.isEmpty()) {
            return; // not a subscription event; acknowledge and ignore
        }

        Optional<User> maybeUser = resolveUser(subscription, subscriptionId);
        if (maybeUser.isEmpty()) {
            System.err.println("[BillingService] Webhook: no user found for " + subscriptionId);
            return; // acknowledge — retrying won't help
        }
        User user = maybeUser.get();

        switch (eventName) {
            case "subscription.activated", "subscription.charged", "subscription.resumed" -> {
                Plan plan = planFromNotes(subscription)
                        .orElse(subscriptionId.equals(user.getPendingSubscriptionId())
                                ? user.getPendingPlan() : user.getPlan());
                if (plan != null && plan != Plan.FREE) {
                    activate(user, plan, subscriptionId, subscription.path("status").asText("active"));
                }
            }
            case "subscription.cancelled", "subscription.halted",
                 "subscription.completed", "subscription.expired" -> {
                // Only downgrade if this event is about the subscription that backs the plan
                if (subscriptionId.equals(user.getRazorpaySubscriptionId())) {
                    user.setPlan(Plan.FREE);
                    user.setRazorpaySubscriptionId(null);
                    user.setSubscriptionStatus(subscription.path("status").asText("cancelled"));
                    userRepository.save(user);
                    System.out.println("[BillingService] User " + user.getId() + " downgraded to FREE ("
                            + eventName + ")");
                }
            }
            case "subscription.paused" -> {
                if (subscriptionId.equals(user.getRazorpaySubscriptionId())) {
                    user.setSubscriptionStatus("paused");
                    userRepository.save(user);
                }
            }
            default -> { /* acknowledge unhandled events */ }
        }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private void activate(User user, Plan plan, String subscriptionId, String gatewayStatus) {
        String previousSubscription = user.getRazorpaySubscriptionId();

        user.setPlan(plan);
        user.setRazorpaySubscriptionId(subscriptionId);
        user.setSubscriptionStatus(gatewayStatus);
        if (subscriptionId.equals(user.getPendingSubscriptionId())) {
            user.setPendingSubscriptionId(null);
            user.setPendingPlan(null);
        }
        userRepository.save(user);
        System.out.println("[BillingService] User " + user.getId() + " activated on " + plan
                + " via " + subscriptionId);

        // Upgrading replaces the old subscription — stop billing it.
        if (previousSubscription != null && !previousSubscription.equals(subscriptionId)) {
            try {
                gateway.cancelSubscription(previousSubscription, false);
                System.out.println("[BillingService] Cancelled superseded subscription " + previousSubscription);
            } catch (Exception e) {
                System.err.println("[BillingService] Failed to cancel superseded subscription "
                        + previousSubscription + ": " + e.getMessage());
            }
        }
    }

    private Optional<User> resolveUser(JsonNode subscription, String subscriptionId) {
        // Preferred: the userId we stamped into notes at checkout time
        JsonNode notes = subscription.path("notes");
        if (notes.isObject() && notes.hasNonNull("userId")) {
            try {
                Optional<User> byId = userRepository.findById(Long.valueOf(notes.get("userId").asText()));
                if (byId.isPresent()) return byId;
            } catch (NumberFormatException ignored) {
            }
        }
        // Fallback: match by stored subscription ids
        return userRepository.findByRazorpaySubscriptionId(subscriptionId)
                .or(() -> userRepository.findByPendingSubscriptionId(subscriptionId));
    }

    private static Optional<Plan> planFromNotes(JsonNode subscription) {
        JsonNode notes = subscription.path("notes");
        if (notes.isObject() && notes.hasNonNull("plan")) {
            try {
                return Optional.of(Plan.valueOf(notes.get("plan").asText()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return Optional.empty();
    }

    private Plan parsePaidPlan(String planName) {
        Plan plan;
        try {
            plan = Plan.valueOf(planName.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown plan: " + planName);
        }
        if (plan == Plan.FREE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Downgrade to Free by cancelling your subscription");
        }
        return plan;
    }

    private String razorpayPlanIdFor(Plan plan) {
        String id = switch (plan) {
            case CREATOR -> creatorPlanId;
            case SCALE -> scalePlanId;
            default -> "";
        };
        if (id.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The " + plan.getDisplayName() + " plan is not configured for payments yet");
        }
        return id;
    }

    private static String hmacSha256Hex(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
