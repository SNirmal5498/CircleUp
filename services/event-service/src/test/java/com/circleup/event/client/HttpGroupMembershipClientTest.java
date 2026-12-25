package com.circleup.event.client;

import com.circleup.event.config.GroupServiceProperties;
import com.circleup.event.security.CorrelationIdFilter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpGroupMembershipClientTest {

	private HttpServer server;
	private HttpGroupMembershipClient client;
	private volatile int responseStatus = HttpStatus.OK.value();
	private volatile String responseBody = "{}";
	private final AtomicReference<String> observedMethod = new AtomicReference<>();
	private final AtomicReference<String> observedPath = new AtomicReference<>();
	private final AtomicReference<String> observedAuthHeader = new AtomicReference<>();
	private final AtomicReference<String> observedCorrelationId = new AtomicReference<>();

	@BeforeEach
	void setUp() throws IOException {
		RequestContextHolder.resetRequestAttributes();

		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api/groups/", exchange -> {
			observedMethod.set(exchange.getRequestMethod());
			observedPath.set(exchange.getRequestURI().getPath());
			observedAuthHeader.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
			observedCorrelationId.set(exchange.getRequestHeaders().getFirst(CorrelationIdFilter.CORRELATION_HEADER));

			byte[] payload = responseBody.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
			if (payload.length == 0) {
				exchange.sendResponseHeaders(responseStatus, -1);
			} else {
				exchange.sendResponseHeaders(responseStatus, payload.length);
				try (OutputStream out = exchange.getResponseBody()) {
					out.write(payload);
				}
			}
		});
		server.start();

		GroupServiceProperties properties = new GroupServiceProperties();
		properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/");
		properties.setConnectTimeout(Duration.ofSeconds(2));
		properties.setReadTimeout(Duration.ofSeconds(3));
		client = new HttpGroupMembershipClient(properties);
	}

	@AfterEach
	void tearDown() {
		RequestContextHolder.resetRequestAttributes();
		if (server != null) {
			server.stop(0);
		}
	}

	@Test
	void returnsTrueWhenMemberIsFoundAndForwardsAuthAndCorrelationHeaders() {
		UUID groupId = UUID.randomUUID();
		UUID memberId = UUID.randomUUID();

		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer test-jwt-token");
		request.addHeader(CorrelationIdFilter.CORRELATION_HEADER, "req-group-123");
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

		responseStatus = HttpStatus.OK.value();
		responseBody = """
				{
				  "groupId": "%s",
				  "name": "Weekend Trip",
				  "members": [
				    { "userId": "%s", "role": "OWNER" }
				  ]
				}
				""".formatted(groupId, memberId);

		boolean result = client.isGroupMember(groupId, memberId);

		assertThat(result).isTrue();
		assertThat(observedMethod.get()).isEqualTo("GET");
		assertThat(observedPath.get()).isEqualTo("/api/groups/" + groupId);
		assertThat(observedAuthHeader.get()).isEqualTo("Bearer test-jwt-token");
		assertThat(observedCorrelationId.get()).isEqualTo("req-group-123");
	}

	@Test
	void returnsFalseWhenUserIsNotInMembersList() {
		UUID groupId = UUID.randomUUID();
		UUID otherMemberId = UUID.randomUUID();
		UUID outsiderId = UUID.randomUUID();

		responseStatus = HttpStatus.OK.value();
		responseBody = """
				{
				  "groupId": "%s",
				  "members": [
				    { "userId": "%s", "role": "OWNER" },
				    { "userId": "not-a-valid-uuid", "role": "MEMBER" },
				    { "userId": "  ", "role": "MEMBER" }
				  ]
				}
				""".formatted(groupId, otherMemberId);

		assertThat(client.isGroupMember(groupId, outsiderId)).isFalse();
	}

	@Test
	void returnsFalseWhenGroupServiceReturns404() {
		UUID groupId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();

		responseStatus = HttpStatus.NOT_FOUND.value();
		responseBody = """
				{
				  "code": "GROUP_NOT_FOUND",
				  "message": "Group not found"
				}
				""";

		assertThat(client.isGroupMember(groupId, userId)).isFalse();
	}

	@Test
	void throwsGroupMembershipUnavailableExceptionWhenServerErrorsOrUnreachable() {
		UUID groupId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();

		responseStatus = HttpStatus.INTERNAL_SERVER_ERROR.value();
		responseBody = """
				{ "code": "INTERNAL_ERROR" }
				""";
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);

		responseStatus = HttpStatus.SERVICE_UNAVAILABLE.value();
		responseBody = """
				{ "code": "SERVICE_UNAVAILABLE" }
				""";
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);

		responseStatus = HttpStatus.UNAUTHORIZED.value();
		responseBody = """
				{ "code": "UNAUTHORIZED" }
				""";
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);

		server.stop(0);
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
	}

	@Test
	void throwsGroupMembershipUnavailableExceptionForIncompleteOrMalformedResponse() {
		UUID groupId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();

		// Incomplete JSON without "members" field (group.members() == null)
		responseStatus = HttpStatus.OK.value();
		responseBody = """
				{
				  "groupId": "%s",
				  "name": "Incomplete Group"
				}
				""".formatted(groupId);
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);

		// Empty body (group == null)
		responseStatus = HttpStatus.OK.value();
		responseBody = "";
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);

		// Malformed JSON payload
		responseStatus = HttpStatus.OK.value();
		responseBody = "{not-valid-json";
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
	}

	@Test
	void checksGroupOwnerRoleAndFailsClosedOnErrors() {
		UUID groupId = UUID.randomUUID();
		UUID ownerId = UUID.randomUUID();
		UUID memberId = UUID.randomUUID();

		responseStatus = HttpStatus.OK.value();
		responseBody = """
				{
				  "groupId": "%s",
				  "members": [
				    { "userId": "%s", "role": "OWNER" },
				    { "userId": "%s", "role": "MEMBER" }
				  ]
				}
				""".formatted(groupId, ownerId, memberId);

		assertThat(client.isGroupOwner(groupId, ownerId)).isTrue();
		assertThat(client.isGroupOwner(groupId, memberId)).isFalse();

		responseStatus = HttpStatus.NOT_FOUND.value();
		responseBody = """
				{ "code": "GROUP_NOT_FOUND" }
				""";
		assertThat(client.isGroupOwner(groupId, ownerId)).isFalse();

		responseStatus = HttpStatus.SERVICE_UNAVAILABLE.value();
		responseBody = """
				{ "code": "SERVICE_UNAVAILABLE" }
				""";
		assertThatThrownBy(() -> client.isGroupOwner(groupId, ownerId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
	}
}
