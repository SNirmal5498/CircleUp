package com.circleup.auth.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 3 / Swagger UI configuration including Bearer JWT authorization scheme.
 */
@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true", matchIfMissing = true)
public class OpenApiConfig {

	public static final String BEARER_AUTH_SCHEME = "bearerAuth";

	@Bean
	public OpenAPI authServiceOpenApi() {
		return new OpenAPI()
				.info(new Info()
						.title("CircleUp Auth Service API")
						.version("v1")
						.description("Authentication, registration, and JWT identity endpoints for CircleUp."))
				.components(new Components()
						.addSecuritySchemes(
								BEARER_AUTH_SCHEME,
								new SecurityScheme()
										.type(SecurityScheme.Type.HTTP)
										.scheme("bearer")
										.bearerFormat("JWT")
										.description("Enter the JWT accessToken returned by /api/auth/register or /api/auth/login.")
						));
	}
}
