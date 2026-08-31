package com.streaming.app.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.time.Duration;

/**
 * Per-IP rate limiting for the unauthenticated auth endpoints, so credential
 * stuffing and signup/email-flood abuse cost the attacker something.
 *
 * Buckets live in-process (Caffeine, bounded + expiring). That is correct for a
 * single App Service instance; scaling out horizontally would need a shared
 * store (bucket4j-redis) since each instance would otherwise allow the full quota.
 *
 * Registered inside the Spring Security chain *after* CorsFilter, so a rejected
 * request still carries CORS headers and the browser sees the 429 body rather
 * than an opaque network error.
 */
@Slf4j
public class AuthRateLimitFilter extends OncePerRequestFilter {

    /** Credential-guessing surface: login and the token-consuming endpoints. */
    private static final Bandwidth SENSITIVE_LIMIT = Bandwidth.builder()
            .capacity(10)
            .refillIntervally(10, Duration.ofMinutes(15))
            .build();

    /** Endpoints that send mail — abuse here costs money and reputation. */
    private static final Bandwidth EMAIL_LIMIT = Bandwidth.builder()
            .capacity(5)
            .refillIntervally(5, Duration.ofHours(1))
            .build();

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(2))
            .maximumSize(100_000)
            .build();

    private final boolean enabled;

    public AuthRateLimitFilter(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String path = request.getRequestURI();
        if (!enabled || !"POST".equalsIgnoreCase(request.getMethod()) || !path.startsWith("/api/auth/")) {
            chain.doFilter(request, response);
            return;
        }

        Bandwidth limit = limitFor(path);
        if (limit == null) {
            chain.doFilter(request, response);
            return;
        }

        String key = path + "|" + clientIp(request);
        Bucket bucket = buckets.get(key, k -> Bucket.builder().addLimit(limit).build());

        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
            chain.doFilter(request, response);
            return;
        }

        long retryAfterSeconds = Math.max(1, probe.getNanosToWaitForRefill() / 1_000_000_000L);
        log.warn("Rate limited {} on {} for {}s", clientIp(request), path, retryAfterSeconds);

        response.setStatus(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType("application/json");
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.getWriter().write(String.format(
                "{\"message\":\"Too many attempts. Please try again in %s.\"}",
                humanizeWait(retryAfterSeconds)));
    }

    private static Bandwidth limitFor(String path) {
        return switch (path) {
            case "/api/auth/login",
                 "/api/auth/reset-password",
                 "/api/auth/verify-email" -> SENSITIVE_LIMIT;
            case "/api/auth/register",
                 "/api/auth/forgot-password",
                 "/api/auth/resend-verification" -> EMAIL_LIMIT;
            default -> null;
        };
    }

    /**
     * Azure App Service terminates TLS upstream, so the caller's address arrives
     * in X-Forwarded-For; the first entry is the original client.
     */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            // App Service appends :port to the forwarded address
            int colon = first.lastIndexOf(':');
            if (colon > 0 && first.indexOf(':') == colon) {
                first = first.substring(0, colon);
            }
            if (!first.isEmpty()) return first;
        }
        return request.getRemoteAddr();
    }

    private static String humanizeWait(long seconds) {
        if (seconds < 60) return seconds + " seconds";
        long minutes = (seconds + 59) / 60;
        return minutes + (minutes == 1 ? " minute" : " minutes");
    }
}
