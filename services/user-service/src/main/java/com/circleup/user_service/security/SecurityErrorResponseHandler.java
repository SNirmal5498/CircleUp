package com.circleup.user_service.security;

import java.io.IOException;
import java.time.Instant;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import com.circleup.user_service.web.ErrorResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes CircleUp's standard {@link ErrorResponse} JSON envelope for security
 * filter-chain failures, which occur before requests reach
 * {@code @RestControllerAdvice}:
 * - HTTP 401 {@code UNAUTHORIZED} / {@code INVALID_TOKEN} / {@code TOKEN_REVOKED}
 * - HTTP 403 {@code FORBIDDEN}
 * - HTTP 503 {@code AUTH_REVOCATION_UNAVAILABLE} (when Redis is unavailable)
 */
public class SecurityErrorResponseHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public SecurityErrorResponseHandler() {
        this(JsonMapper.builder().build());
    }

    public SecurityErrorResponseHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        HttpStatus status = HttpStatus.UNAUTHORIZED;
        String code = "UNAUTHORIZED";
        String message = "Authentication is required to access this resource.";

        if (authException instanceof InvalidBearerTokenException bearerEx) {
            String errorCode = resolveErrorCode(bearerEx);
            if (TokenVersionJwtValidator.ERROR_REVOCATION_UNAVAILABLE.equals(errorCode)) {
                status = HttpStatus.SERVICE_UNAVAILABLE;
                code = "AUTH_REVOCATION_UNAVAILABLE";
                message = "Authentication revocation verification is currently unavailable.";
            } else if (TokenVersionJwtValidator.ERROR_TOKEN_REVOKED.equals(errorCode)) {
                code = "TOKEN_REVOKED";
                message = "Token has been revoked.";
            } else {
                code = "INVALID_TOKEN";
                message = "The provided bearer token is invalid or expired.";
            }
        }

        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }

        writeError(request, response, status, code, message);
    }

    @Override
    public void handle(HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        writeError(request, response, HttpStatus.FORBIDDEN,
                "FORBIDDEN", "You do not have permission to perform this action.");
    }

    private String resolveErrorCode(InvalidBearerTokenException bearerEx) {
        if (bearerEx.getCause() instanceof JwtValidationException validationEx) {
            for (OAuth2Error error : validationEx.getErrors()) {
                if (TokenVersionJwtValidator.ERROR_REVOCATION_UNAVAILABLE.equals(error.getErrorCode())
                        || TokenVersionJwtValidator.ERROR_TOKEN_REVOKED.equals(error.getErrorCode())) {
                    return error.getErrorCode();
                }
            }
        }
        return bearerEx.getError() != null ? bearerEx.getError().getErrorCode() : null;
    }

    private void writeError(HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            String code,
            String message) throws IOException {
        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                code,
                message,
                request.getRequestURI(),
                null);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
