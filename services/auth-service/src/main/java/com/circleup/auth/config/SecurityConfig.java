package com.circleup.auth.config;

import com.circleup.auth.security.AuthRateLimitFilter;
import com.circleup.auth.security.CorrelationIdFilter;
import com.circleup.auth.security.JwtAuthenticationFilter;
import com.circleup.auth.security.SecurityAccessDeniedHandler;
import com.circleup.auth.security.SecurityAuthenticationEntryPoint;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;

/**
 * Stateless Spring Security configuration for Auth Service.
 * Permits Actuator health checks, public auth endpoints, and (in non-production) OpenAPI/Swagger routes.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({
		JwtProperties.class,
		RateLimitProperties.class,
		RefreshTokenProperties.class,
		AdminBootstrapProperties.class,
		EmailVerificationProperties.class,
		PasswordResetProperties.class,
		MailProperties.class,
		EmailOutboxProperties.class,
		UserProfileSyncProperties.class
})
public class SecurityConfig {

	private final JwtAuthenticationFilter jwtAuthenticationFilter;
	private final AuthRateLimitFilter authRateLimitFilter;
	private final CorrelationIdFilter correlationIdFilter;
	private final SecurityAuthenticationEntryPoint authenticationEntryPoint;
	private final SecurityAccessDeniedHandler accessDeniedHandler;
	private final boolean apiDocsEnabled;
	private final boolean swaggerUiEnabled;

	public SecurityConfig(
			JwtAuthenticationFilter jwtAuthenticationFilter,
			AuthRateLimitFilter authRateLimitFilter,
			CorrelationIdFilter correlationIdFilter,
			SecurityAuthenticationEntryPoint authenticationEntryPoint,
			SecurityAccessDeniedHandler accessDeniedHandler,
			@Value("${springdoc.api-docs.enabled:true}") boolean apiDocsEnabled,
			@Value("${springdoc.swagger-ui.enabled:true}") boolean swaggerUiEnabled
	) {
		this.jwtAuthenticationFilter = jwtAuthenticationFilter;
		this.authRateLimitFilter = authRateLimitFilter;
		this.correlationIdFilter = correlationIdFilter;
		this.authenticationEntryPoint = authenticationEntryPoint;
		this.accessDeniedHandler = accessDeniedHandler;
		this.apiDocsEnabled = apiDocsEnabled;
		this.swaggerUiEnabled = swaggerUiEnabled;
	}

	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		return http
				.csrf(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint(authenticationEntryPoint)
						.accessDeniedHandler(accessDeniedHandler)
				)
				.authorizeHttpRequests(auth -> {
					auth.requestMatchers("/actuator/health", "/actuator/health/**").permitAll();
					if (apiDocsEnabled) {
						auth.requestMatchers("/v3/api-docs", "/v3/api-docs/**").permitAll();
					}
					if (swaggerUiEnabled) {
						auth.requestMatchers("/swagger-ui.html", "/swagger-ui/**").permitAll();
					}
					auth.requestMatchers(
							HttpMethod.POST,
							"/api/auth/register",
							"/api/auth/login",
							"/api/auth/refresh",
							"/api/auth/logout",
							"/api/auth/verify-email",
							"/api/auth/resend-verification",
							"/api/auth/forgot-password",
							"/api/auth/reset-password"
					).permitAll();
					auth.requestMatchers("/api/admin/**").hasRole("ADMIN");
					auth.anyRequest().authenticated();
				})
				.addFilterBefore(correlationIdFilter, SecurityContextHolderFilter.class)
				.addFilterBefore(authRateLimitFilter, UsernamePasswordAuthenticationFilter.class)
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
				.build();
	}

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}
}
