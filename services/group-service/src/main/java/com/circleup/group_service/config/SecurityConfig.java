package com.circleup.group_service.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security configuration for Group Service.
 *
 * ===========================================================================
 * INTEGRATION POINT (BLOCKED — REQUIRES AGENT 1 / AUTH SERVICE CONTRACT)
 * ===========================================================================
 * Architecture requires bearer-JWT authentication. The signing key, issuer,
 * audience and claim names are still PROPOSED (ADR 0001 section 7.1) and no
 * api-contracts document exists yet, so genuine verification cannot be
 * implemented without inventing security theater. Until the contract lands:
 *   - security stays enabled and stateless (bearer-token model),
 *   - CSRF is disabled, correct for a cookie-less JSON API,
 *   - /actuator/health stays public for readiness probes,
 *   - /api/groups/** and /api/invitations/** are reachable so the domain can
 *     be exercised end-to-end; "caller" identities in payloads are therefore
 *     UNVERIFIED and owner checks are structural, not cryptographic.
 *
 * When the JWT contract is published, this configuration must gain token
 * verification, must drop both permit rules, and owner-only operations must
 * compare the token subject instead of payload fields.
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
                        .requestMatchers("/api/groups/**", "/api/invitations/**").permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }
}
