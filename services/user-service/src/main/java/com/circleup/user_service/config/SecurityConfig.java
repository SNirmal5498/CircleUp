package com.circleup.user_service.config;

import java.time.Clock;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import com.circleup.user_service.security.JwtClaimsValidator;
import com.circleup.user_service.security.JwtProperties;
import com.circleup.user_service.security.JwtRoleConverter;
import com.circleup.user_service.security.RedisTokenVersionStore;
import com.circleup.user_service.security.SecurityErrorResponseHandler;
import com.circleup.user_service.security.TokenVersionJwtValidator;
import com.circleup.user_service.security.TokenVersionProperties;
import com.circleup.user_service.security.TokenVersionStore;

/**
 * Spring Security configuration for User Service (OAuth2 Resource Server).
 *
 * Security model:
 * - Stateless bearer-token authentication (no HTTP sessions, CSRF disabled).
 * - User Service independently verifies HS256 JWTs issued by Auth Service
 *   without relying on gateway authentication.
 * - Verifies JWT {@code ver} via read-only Redis GET ({@link RedisTokenVersionStore});
 *   revoked/missing/disabled/invalid values return 401 {@code TOKEN_REVOKED},
 *   and Redis outages return 503 {@code AUTH_REVOCATION_UNAVAILABLE}.
 * - {@code /actuator/health} remains publicly accessible for readiness probes.
 * - {@code /api/users/**} and all other endpoints require a valid JWT.
 * - Filter-chain 401, 403, and 503 responses use CircleUp's {@code ErrorResponse}
 *   JSON envelope via {@link SecurityErrorResponseHandler}.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties({JwtProperties.class, TokenVersionProperties.class})
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            JwtDecoder jwtDecoder,
            JwtProperties jwtProperties,
            SecurityErrorResponseHandler securityErrorResponseHandler) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/api/users/**").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(securityErrorResponseHandler)
                        .accessDeniedHandler(securityErrorResponseHandler))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder)
                                .jwtAuthenticationConverter(new JwtRoleConverter(jwtProperties.rolesClaim())))
                        .authenticationEntryPoint(securityErrorResponseHandler)
                        .accessDeniedHandler(securityErrorResponseHandler));
        return http.build();
    }

    @Bean
    public SecurityErrorResponseHandler securityErrorResponseHandler() {
        return new SecurityErrorResponseHandler();
    }

    @Bean
    @ConditionalOnMissingBean(TokenVersionStore.class)
    public TokenVersionStore tokenVersionStore(StringRedisTemplate stringRedisTemplate,
            TokenVersionProperties tokenVersionProperties) {
        return new RedisTokenVersionStore(stringRedisTemplate, tokenVersionProperties);
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtProperties properties, TokenVersionStore tokenVersionStore) {
        return buildJwtDecoder(properties, tokenVersionStore, Clock.systemUTC());
    }

    /**
     * Builds the Nimbus HS256 {@link JwtDecoder} with full Auth Service claim
     * validation followed by read-only Redis token-version validation.
     *
     * Exposed as a static helper so unit/security tests exercise the exact same
     * decoder pipeline with an injected {@link Clock} and test {@link TokenVersionStore}.
     */
    public static JwtDecoder buildJwtDecoder(JwtProperties properties,
            TokenVersionStore tokenVersionStore,
            Clock clock) {
        SecretKey secretKey = new SecretKeySpec(properties.secretBytes(), "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        JwtTimestampValidator timestampValidator = new JwtTimestampValidator(properties.clockSkew());
        timestampValidator.setClock(clock);

        OAuth2TokenValidator<Jwt> coreValidator = new DelegatingOAuth2TokenValidator<>(List.of(
                timestampValidator,
                new JwtIssuerValidator(properties.issuer()),
                new JwtClaimsValidator(properties, clock)));

        TokenVersionJwtValidator versionValidator =
                new TokenVersionJwtValidator(tokenVersionStore, properties.versionClaim());

        // Run revocation/version lookup ONLY after signature, timestamp, issuer,
        // and required claims pass, avoiding unnecessary Redis calls on bad tokens.
        decoder.setJwtValidator(jwt -> {
            OAuth2TokenValidatorResult coreResult = coreValidator.validate(jwt);
            if (coreResult.hasErrors()) {
                return coreResult;
            }
            return versionValidator.validate(jwt);
        });

        return decoder;
    }
}
