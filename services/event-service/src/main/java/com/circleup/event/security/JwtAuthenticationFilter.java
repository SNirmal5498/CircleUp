package com.circleup.event.security;

import com.nimbusds.jwt.JWTClaimsSet;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_CODE_ATTRIBUTE =
            "circleup.auth.error_code";

    public static final String ERROR_CODE_UNAUTHORIZED = "UNAUTHORIZED";
    public static final String ERROR_CODE_TOKEN_EXPIRED = "TOKEN_EXPIRED";
    public static final String ERROR_CODE_INVALID_TOKEN = "INVALID_TOKEN";
    public static final String ERROR_CODE_TOKEN_REVOKED = "TOKEN_REVOKED";
    public static final String ERROR_CODE_REVOCATION_UNAVAILABLE =
            "AUTH_REVOCATION_UNAVAILABLE";

    private static final Logger log =
            LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtValidationService jwtValidationService;
    private final AccessTokenVersionStore tokenVersionStore;

    public JwtAuthenticationFilter(
            JwtValidationService jwtValidationService,
            AccessTokenVersionStore tokenVersionStore
    ) {
        this.jwtValidationService = Objects.requireNonNull(
                jwtValidationService,
                "jwtValidationService must not be null"
        );

        this.tokenVersionStore = Objects.requireNonNull(
                tokenVersionStore,
                "tokenVersionStore must not be null"
        );
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();

        if (token.isEmpty()) {
            SecurityContextHolder.clearContext();
            request.setAttribute(
                    AUTH_ERROR_CODE_ATTRIBUTE,
                    ERROR_CODE_INVALID_TOKEN
            );
            log.debug("Rejected empty Bearer token");
            filterChain.doFilter(request, response);
            return;
        }

        try {
            JWTClaimsSet claims =
                    jwtValidationService.parseAndValidateToken(token);

            UUID userId = jwtValidationService.extractUserId(claims);

            Long tokenVersion =
                    JwtValidationService.extractTokenVersion(claims);

            if (tokenVersion == null) {
                SecurityContextHolder.clearContext();
                request.setAttribute(
                        AUTH_ERROR_CODE_ATTRIBUTE,
                        ERROR_CODE_INVALID_TOKEN
                );
                log.debug("Rejected JWT missing valid token version");
                filterChain.doFilter(request, response);
                return;
            }

            AccessTokenVersionStore.ValidationStatus status =
                    tokenVersionStore.validateTokenVersion(
                            userId,
                            tokenVersion
                    );

            if (status == AccessTokenVersionStore.ValidationStatus.UNAVAILABLE) {
                SecurityContextHolder.clearContext();
                request.setAttribute(
                        AUTH_ERROR_CODE_ATTRIBUTE,
                        ERROR_CODE_REVOCATION_UNAVAILABLE
                );
                log.warn("Redis token revocation store is unavailable");
                filterChain.doFilter(request, response);
                return;
            }

            if (status != AccessTokenVersionStore.ValidationStatus.VALID) {
                SecurityContextHolder.clearContext();
                request.setAttribute(
                        AUTH_ERROR_CODE_ATTRIBUTE,
                        ERROR_CODE_TOKEN_REVOKED
                );
                log.debug("Rejected revoked or missing-version JWT token");
                filterChain.doFilter(request, response);
                return;
            }

            if (SecurityContextHolder.getContext().getAuthentication() == null) {

                List<SimpleGrantedAuthority> authorities =
                        jwtValidationService.extractRoles(claims)
                                .stream()
                                .map(SimpleGrantedAuthority::new)
                                .toList();

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                userId.toString(),
                                null,
                                authorities
                        );

                authentication.setDetails(
                        new WebAuthenticationDetailsSource()
                                .buildDetails(request)
                );

                SecurityContextHolder.getContext()
                        .setAuthentication(authentication);
            }

        } catch (JwtValidationException ex) {
            SecurityContextHolder.clearContext();
            boolean expired = ex.getReason() == JwtValidationException.Reason.TOKEN_EXPIRED;
            request.setAttribute(
                    AUTH_ERROR_CODE_ATTRIBUTE,
                    expired ? ERROR_CODE_TOKEN_EXPIRED : ERROR_CODE_INVALID_TOKEN
            );
            log.debug(
                    "Rejected invalid JWT token ({}: {})",
                    ex.getReason(),
                    ex.getMessage()
            );

        } catch (IllegalArgumentException ex) {
            SecurityContextHolder.clearContext();
            request.setAttribute(
                    AUTH_ERROR_CODE_ATTRIBUTE,
                    ERROR_CODE_INVALID_TOKEN
            );
            log.debug(
                    "Rejected invalid JWT token ({})",
                    ex.getClass().getSimpleName()
            );
        }

        filterChain.doFilter(request, response);
    }
}
