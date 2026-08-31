package com.streaming.app.security;

import com.streaming.app.model.ApiKey;
import com.streaming.app.model.User;
import com.streaming.app.repository.ApiKeyRepository;
import com.streaming.app.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Authenticates requests either by "Authorization: Bearer <jwt>" (console sessions)
 * or by "X-Api-Key: fx_..." (developer API). On success the authenticated User
 * entity is set as the SecurityContext principal.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final ApiKeyRepository apiKeyRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            resolveUser(request).ifPresent(user -> {
                UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                        user, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
            });
        }
        chain.doFilter(request, response);
    }

    private Optional<User> resolveUser(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                Long userId = jwtService.extractUserId(authHeader.substring(7));
                return userRepository.findById(userId).filter(User::isEnabled);
            } catch (Exception e) {
                return Optional.empty();
            }
        }

        String apiKeyHeader = request.getHeader("X-Api-Key");
        if (apiKeyHeader != null && !apiKeyHeader.isBlank()) {
            String hash = ApiKeyHasher.sha256Hex(apiKeyHeader.trim());
            Optional<ApiKey> key = apiKeyRepository.findBySecretHashAndRevokedFalse(hash);
            key.ifPresent(k -> {
                k.setLastUsedAt(LocalDateTime.now());
                apiKeyRepository.save(k);
            });
            return key.map(ApiKey::getUser).filter(User::isEnabled);
        }

        return Optional.empty();
    }
}
