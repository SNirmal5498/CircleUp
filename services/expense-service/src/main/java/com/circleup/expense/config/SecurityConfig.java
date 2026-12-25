package com.circleup.expense.config;

import com.circleup.expense.client.GrpcClientProperties;
import com.circleup.expense.security.CorrelationIdFilter;
import com.circleup.expense.security.JwtAuthenticationFilter;
import com.circleup.expense.security.SecurityAccessDeniedHandler;
import com.circleup.expense.security.SecurityAuthenticationEntryPoint;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;

/**
 * Stateless Spring Security configuration for Expense Service.
 * Permits Actuator health checks and requires valid, non-revoked Bearer JWTs for all other endpoints.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({JwtProperties.class, GroupServiceProperties.class, GrpcClientProperties.class})
public class SecurityConfig {

	private final CorrelationIdFilter correlationIdFilter;
	private final JwtAuthenticationFilter jwtAuthenticationFilter;
	private final SecurityAuthenticationEntryPoint authenticationEntryPoint;
	private final SecurityAccessDeniedHandler accessDeniedHandler;

	public SecurityConfig(
			CorrelationIdFilter correlationIdFilter,
			JwtAuthenticationFilter jwtAuthenticationFilter,
			SecurityAuthenticationEntryPoint authenticationEntryPoint,
			SecurityAccessDeniedHandler accessDeniedHandler
	) {
		this.correlationIdFilter = correlationIdFilter;
		this.jwtAuthenticationFilter = jwtAuthenticationFilter;
		this.authenticationEntryPoint = authenticationEntryPoint;
		this.accessDeniedHandler = accessDeniedHandler;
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
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
						.anyRequest().authenticated()
				)
				.addFilterBefore(correlationIdFilter, SecurityContextHolderFilter.class)
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
				.build();
	}
}
