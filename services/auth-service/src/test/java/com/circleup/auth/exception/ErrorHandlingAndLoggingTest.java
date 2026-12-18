package com.circleup.auth.exception;

import com.circleup.auth.dto.ApiErrorResponse;
import com.circleup.auth.security.SecurityAccessDeniedHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ErrorHandlingAndLoggingTest {

	private final ObjectMapper objectMapper = new ObjectMapper();
	private final ApiErrorResponseFactory factory = new ApiErrorResponseFactory(objectMapper);
	private final GlobalExceptionHandler globalExceptionHandler = new GlobalExceptionHandler(factory);
	private final SecurityAccessDeniedHandler accessDeniedHandler = new SecurityAccessDeniedHandler(factory);

	@Test
	void accessDeniedHandlerWritesAdr403PayloadWithoutLeakingExceptionMessage() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/admin");
		request.addHeader("X-Request-Id", "req-403-check");
		MockHttpServletResponse response = new MockHttpServletResponse();

		accessDeniedHandler.handle(request, response, new AccessDeniedException("Internal ACL detail secret"));

		assertEquals(403, response.getStatus());
		String body = response.getContentAsString();
		assertFalse(body.contains("Internal ACL detail secret"));

		JsonNode json = objectMapper.readTree(body);
		assertEquals(403, json.get("status").asInt());
		assertEquals("Forbidden", json.get("error").asString());
		assertEquals("FORBIDDEN", json.get("code").asString());
		assertEquals("You do not have permission to access this resource.", json.get("message").asString());
		assertEquals("/api/auth/admin", json.get("path").asString());
		assertEquals("req-403-check", json.get("correlationId").asString());
	}

	@Test
	void unexpectedExceptionReturnsSafe500PayloadWithoutInternalDetails() {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
		request.addHeader("X-Request-Id", "req-500-check");

		ResponseEntity<ApiErrorResponse> response = globalExceptionHandler.handleUnexpected(
				new RuntimeException("jdbc:postgresql://secret-host:5432/circleup password=leaked"),
				request
		);

		assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
		ApiErrorResponse body = response.getBody();
		assertNotNull(body);
		assertEquals(500, body.status());
		assertEquals("Internal Server Error", body.error());
		assertEquals("INTERNAL_ERROR", body.code());
		assertEquals("An unexpected error occurred.", body.message());
		assertEquals("/api/auth/login", body.path());
		assertEquals("req-500-check", body.correlationId());
		assertFalse(body.message().contains("secret-host"));
		assertFalse(body.message().contains("password"));
	}
}
