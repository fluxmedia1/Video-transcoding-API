package com.streaming.app.config;

import com.streaming.app.security.AuthRateLimitFilter;
import com.streaming.app.security.JwtAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Value("${cors.allowed-origins}")
    private String allowedOrigins;

    @Value("${app.rate-limit.enabled:true}")
    private boolean rateLimitEnabled;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // Public endpoints
                        .requestMatchers("/health", "/api/auth/**", "/api/contact").permitAll()
                        // Public share-token playback (token is the capability)
                        .requestMatchers(HttpMethod.GET, "/api/public/**").permitAll()
                        // Razorpay webhook — authenticated by X-Razorpay-Signature HMAC
                        .requestMatchers(HttpMethod.POST, "/api/billing/webhook").permitAll()
                        // S3/EventBridge upload notification (no user session available)
                        .requestMatchers(HttpMethod.POST, "/api/video/videos/uploaded").permitAll()
                        // ECS transcoder callbacks — authenticated by HMAC in EcsSignatureFilter,
                        // which runs before this chain (@Order(HIGHEST_PRECEDENCE))
                        .requestMatchers(HttpMethod.POST,
                                "/api/videos/*/processing",
                                "/api/videos/*/completed",
                                "/api/videos/*/failed").permitAll()
                        // Everything else requires a signed-in user or API key
                        .anyRequest().authenticated()
                )
                // After CorsFilter so a 429 still carries CORS headers and the
                // browser surfaces the message instead of a network error.
                .addFilterAfter(new AuthRateLimitFilter(rateLimitEnabled),
                        org.springframework.web.filter.CorsFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        config.setAllowedOriginPatterns(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("Content-Type"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
