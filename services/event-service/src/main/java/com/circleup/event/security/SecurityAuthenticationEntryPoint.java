package com.circleup.event.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class SecurityAuthenticationEntryPoint
        implements AuthenticationEntryPoint {

    private final SecurityErrorResponseWriter errorResponseWriter;

    public SecurityAuthenticationEntryPoint(
            SecurityErrorResponseWriter errorResponseWriter
    ) {
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException {

        Object errorAttr = request.getAttribute(
                JwtAuthenticationFilter.AUTH_ERROR_CODE_ATTRIBUTE
        );

        HttpStatus status = HttpStatus.UNAUTHORIZED;

        String code = JwtAuthenticationFilter.ERROR_CODE_UNAUTHORIZED;
        String message = "Authentication is required.";

        if (JwtAuthenticationFilter.ERROR_CODE_TOKEN_EXPIRED.equals(errorAttr)) {

            code = JwtAuthenticationFilter.ERROR_CODE_TOKEN_EXPIRED;
            message = "Access token has expired.";

        } else if (JwtAuthenticationFilter.ERROR_CODE_TOKEN_REVOKED.equals(errorAttr)) {

            code = JwtAuthenticationFilter.ERROR_CODE_TOKEN_REVOKED;
            message = "Access token has been revoked.";

        } else if (JwtAuthenticationFilter.ERROR_CODE_INVALID_TOKEN.equals(errorAttr)) {

            code = JwtAuthenticationFilter.ERROR_CODE_INVALID_TOKEN;
            message = "Invalid authentication token.";

        } else if (JwtAuthenticationFilter.ERROR_CODE_REVOCATION_UNAVAILABLE.equals(errorAttr)) {

            status = HttpStatus.SERVICE_UNAVAILABLE;
            code = JwtAuthenticationFilter.ERROR_CODE_REVOCATION_UNAVAILABLE;
            message = "Authentication verification is temporarily unavailable. Please try again shortly.";
        }

        errorResponseWriter.writeError(
                request,
                response,
                status,
                code,
                message
        );
    }
}
