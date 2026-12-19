package com.circleup.user_service.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security configuration for User Service.
 *
 * ===========================================================================
 * INTEGRATION POINT (BLOCKED — REQUIRES AGENT 1 / AUTH SERVICE CONTRACT)
 * ===========================================================================
 * The project architecture mandates Spring Security + JWT: requests must carry
 * a Bearer access token whose claims identify the caller, and write operations
 * on /api/users/{userId} must additionally verify that the token's subject
 * matches the profile being changed.
 *
 * That verification is intentionally NOT implemented here because the signing
 * key, issuer, audience and exact claim names are still PROPOSED in ADR 0001
 * section 7.1 and no api-contracts document exists yet. Faking a JWT check
 * (or hard-coding a secret) would create a false sense of security, so this
 * class currently:
 *   - keeps security enabled and stateless (no sessions, bearer-token model),
 *   - disables CSRF, which is correct for a stateless JSON API that does not
 *     use cookie-based authentication,
 *   - permits /actuator/health so Compose/CI readiness probes work, and
 *     permits /api/users/** so the profile API is reachable before Auth ships.
 *
 * As soon as the JWT contract is published, this configuration must gain:
 *   1. token verification (JWKS or shared-secret validation) in the filter
 *      chain,
 *   2. removal of the /api/users/** permit rule,
 *   3. endpoint-level authorization (read = any authenticated user,
 *      write = token subject equals path userId).
 * ===========================================================================
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers("/api/users/**").permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }
}
