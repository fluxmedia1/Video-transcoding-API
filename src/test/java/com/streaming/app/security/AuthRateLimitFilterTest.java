package com.streaming.app.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class AuthRateLimitFilterTest {

    private static MockHttpServletRequest post(String path, String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRequestURI(path);
        request.addHeader("X-Forwarded-For", ip);
        return request;
    }

    private MockHttpServletResponse call(AuthRateLimitFilter filter, MockHttpServletRequest request)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void allowsLoginAttemptsUpToTheLimitThenReturns429() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true);

        for (int i = 1; i <= 10; i++) {
            MockHttpServletResponse response = call(filter, post("/api/auth/login", "203.0.113.5"));
            assertEquals(200, response.getStatus(), "attempt " + i + " should pass");
        }

        MockHttpServletResponse blocked = call(filter, post("/api/auth/login", "203.0.113.5"));
        assertEquals(429, blocked.getStatus());
        assertNotNull(blocked.getHeader("Retry-After"));
        assertTrue(blocked.getContentAsString().contains("Too many attempts"));
    }

    @Test
    void limitsAreScopedPerClientIp() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true);

        for (int i = 0; i < 10; i++) {
            call(filter, post("/api/auth/login", "203.0.113.5"));
        }
        assertEquals(429, call(filter, post("/api/auth/login", "203.0.113.5")).getStatus());

        // A different caller is unaffected by the first one's exhausted bucket
        assertEquals(200, call(filter, post("/api/auth/login", "198.51.100.9")).getStatus());
    }

    @Test
    void mailSendingEndpointsGetTheStricterLimit() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true);

        for (int i = 1; i <= 5; i++) {
            assertEquals(200, call(filter, post("/api/auth/forgot-password", "203.0.113.7")).getStatus(),
                    "attempt " + i + " should pass");
        }
        assertEquals(429, call(filter, post("/api/auth/forgot-password", "203.0.113.7")).getStatus());
    }

    @Test
    void separateEndpointsDoNotShareABudget() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true);

        for (int i = 0; i < 5; i++) {
            call(filter, post("/api/auth/forgot-password", "203.0.113.8"));
        }
        assertEquals(429, call(filter, post("/api/auth/forgot-password", "203.0.113.8")).getStatus());

        // Exhausting forgot-password must not lock the same user out of signing in
        assertEquals(200, call(filter, post("/api/auth/login", "203.0.113.8")).getStatus());
    }

    @Test
    void nonAuthAndNonPostRequestsPassThroughUntouched() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true);

        for (int i = 0; i < 50; i++) {
            MockHttpServletRequest upload = post("/api/video/upload-url", "203.0.113.10");
            assertEquals(200, call(filter, upload).getStatus());
        }

        MockHttpServletRequest get = new MockHttpServletRequest("GET", "/api/auth/me");
        get.setRequestURI("/api/auth/me");
        get.addHeader("X-Forwarded-For", "203.0.113.10");
        for (int i = 0; i < 50; i++) {
            assertEquals(200, call(filter, get).getStatus());
        }
    }

    @Test
    void disabledFilterNeverBlocks() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(false);

        for (int i = 0; i < 30; i++) {
            assertEquals(200, call(filter, post("/api/auth/login", "203.0.113.11")).getStatus());
        }
    }

    @Test
    void fallsBackToRemoteAddressWhenNoForwardedHeader() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(true);

        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRequestURI("/api/auth/login");
            request.setRemoteAddr("192.0.2.44");
            call(filter, request);
        }

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRequestURI("/api/auth/login");
        request.setRemoteAddr("192.0.2.44");
        assertEquals(429, call(filter, request).getStatus());
    }
}
