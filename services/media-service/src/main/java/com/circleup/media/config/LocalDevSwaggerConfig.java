package com.circleup.media.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Local-development-only Swagger UI and OpenAPI configuration.
 * Never active under default or production profiles.
 */
@Configuration
@Profile("local-dev")
public class LocalDevSwaggerConfig {

	private static final String BEARER_SCHEME_NAME = "BearerAuth";

	@Bean
	@Order(1)
	public SecurityFilterChain localDevSwaggerSecurityFilterChain(HttpSecurity http) throws Exception {
		return http
				.securityMatcher("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**")
				.csrf(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
				.build();
	}

	@Bean
	public OpenAPI mediaServiceOpenApi() {
		return new OpenAPI()
				.info(new Info()
						.title("CircleUp Media Service API")
						.version("v1")
						.description("Local development OpenAPI specification for Media Service."))
				.addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME_NAME))
				.components(new Components().addSecuritySchemes(
						BEARER_SCHEME_NAME,
						new SecurityScheme()
								.name(BEARER_SCHEME_NAME)
								.type(SecurityScheme.Type.HTTP)
								.scheme("bearer")
								.bearerFormat("JWT")
				));
	}
}
