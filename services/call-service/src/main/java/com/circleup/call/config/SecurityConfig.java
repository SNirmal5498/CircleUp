package com.circleup.call.config;

import com.circleup.call.client.GrpcClientProperties;
import com.circleup.call.security.JwtAuthenticationFilter;
import com.circleup.call.security.SecurityErrorResponseWriter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless Spring Security configuration for Call Service.
 * Permits Actuator health checks and requires valid, non-revoked Bearer JWTs for all other endpoints.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({JwtProperties.class, GroupServiceProperties.class, GrpcClientProperties.class, LiveKitProperties.class})
public class SecurityConfig {

	private final JwtAuthenticationFilter jwtAuthenticationFilter;
	private final SecurityErrorResponseWriter errorResponseWriter;

	public SecurityConfig(
			JwtAuthenticationFilter jwtAuthenticationFilter,
			SecurityErrorResponseWriter errorResponseWriter
	) {
		this.jwtAuthenticationFilter = jwtAuthenticationFilter;
		this.errorResponseWriter = errorResponseWriter;
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		return http
				.csrf(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, authException) -> {
							Object errorAttr = request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_CODE_ATTRIBUTE);
							HttpStatus status = HttpStatus.UNAUTHORIZED;
							String code = JwtAuthenticationFilter.ERROR_CODE_UNAUTHORIZED;
							String message = "Authentication is required to access this resource.";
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
							errorResponseWriter.writeError(request, response, status, code, message);
						})
						.accessDeniedHandler((request, response, accessDeniedException) ->
								errorResponseWriter.writeError(
										request,
										response,
										HttpStatus.FORBIDDEN,
										"FORBIDDEN",
										"You do not have permission to access this resource."
								)
						)
				)
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
						.anyRequest().authenticated()
				)
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
				.build();
	}
}
