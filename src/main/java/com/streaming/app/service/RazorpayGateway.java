package com.streaming.app.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * Thin client for the Razorpay REST API (subscriptions only). Implemented with
 * java.net.http to avoid an SDK dependency — the two calls we need are trivial.
 * Keys come from env (RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET); when unset,
 * billing endpoints fail with 503 instead of breaking app startup.
 */
@Service
public class RazorpayGateway {

    private static final String BASE_URL = "https://api.razorpay.com/v1";

    private final String keyId;
    private final String keySecret;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ObjectMapper mapper = new ObjectMapper();

    public RazorpayGateway(@Value("${razorpay.key-id:}") String keyId,
                           @Value("${razorpay.key-secret:}") String keySecret) {
        this.keyId = keyId;
        this.keySecret = keySecret;
    }

    public boolean isConfigured() {
        return !keyId.isBlank() && !keySecret.isBlank();
    }

    public String getKeyId() {
        return keyId;
    }

    /**
     * Creates a subscription on a dashboard-defined Razorpay plan. Notes carry
     * the fluxmedia user id + plan so the webhook can resolve them independently.
     * Returns the subscription id (sub_...).
     */
    public String createSubscription(String razorpayPlanId, Map<String, String> notes) {
        ObjectNode body = mapper.createObjectNode();
        body.put("plan_id", razorpayPlanId);
        // 10 years of monthly cycles; the subscription runs until cancelled.
        body.put("total_count", 120);
        body.put("quantity", 1);
        body.put("customer_notify", 1);
        ObjectNode notesNode = body.putObject("notes");
        notes.forEach(notesNode::put);

        JsonNode response = post("/subscriptions", body);
        return response.path("id").asText();
    }

    /** Cancels a subscription; atCycleEnd keeps the paid plan until the period ends. */
    public JsonNode cancelSubscription(String subscriptionId, boolean atCycleEnd) {
        ObjectNode body = mapper.createObjectNode();
        body.put("cancel_at_cycle_end", atCycleEnd ? 1 : 0);
        return post("/subscriptions/" + subscriptionId + "/cancel", body);
    }

    private JsonNode post(String path, ObjectNode body) {
        if (!isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Payments are not configured on this server");
        }
        try {
            String auth = Base64.getEncoder()
                    .encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + path))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + auth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode json = mapper.readTree(response.body());
            if (response.statusCode() >= 400) {
                String description = json.path("error").path("description").asText("Payment gateway error");
                System.err.println("[RazorpayGateway] " + path + " failed (" + response.statusCode() + "): "
                        + response.body());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, description);
            }
            return json;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            System.err.println("[RazorpayGateway] " + path + " failed: " + e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment gateway unreachable");
        }
    }
}
