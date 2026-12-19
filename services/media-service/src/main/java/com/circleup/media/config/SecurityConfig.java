package com.circleup.media.config;

import com.circleup.media.security.JwtAuthenticationFilter;
import com.circleup.media.security.SecurityErrorResponseWriter;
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
 * Stateless Spring Security configuration for Media Service.
 * Permits Actuator health checks and requires valid JWT Bearer authentication for all other endpoints.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(JwtProperties.class)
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
						.authenticationEntryPoint((request, response, authException) ->
								errorResponseWriter.writeError(
										request,
										response,
										HttpStatus.UNAUTHORIZED,
										"UNAUTHORIZED",
										"Authentication is required to access this resource."
								)
						)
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
