package com.circleup.media.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.SocketTimeoutException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpGroupMembershipClientTest {

	private MockRestServiceServer mockServer;
	private HttpGroupMembershipClient client;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("http://circleup-group:8083");
		mockServer = MockRestServiceServer.bindTo(builder).build();
		client = new HttpGroupMembershipClient(builder.build());
		RequestContextHolder.resetRequestAttributes();
	}

	@Test
	void returnsTrueForOwnerAndMemberFalseForNonMemberAndForwardsOnlyAuthAndRequestId() {
		UUID groupId = UUID.randomUUID();
		UUID ownerId = UUID.randomUUID();
		UUID memberId = UUID.randomUUID();
		UUID nonMemberId = UUID.randomUUID();

		MockHttpServletRequest servletRequest = new MockHttpServletRequest();
		servletRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer test-jwt-token");
		servletRequest.addHeader("X-Request-Id", "req-media-123");
		servletRequest.addHeader("X-User-Id", ownerId.toString());
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));

		String body = """
				{
				  "groupId": "%s",
				  "name": "Trip Album Group",
				  "members": [
				    { "userId": "%s", "role": "OWNER" },
				    { "userId": "%s", "role": "MEMBER" }
				  ]
				}
				""".formatted(groupId, ownerId, memberId);

		for (int i = 0; i < 3; i++) {
			mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
					.andExpect(method(HttpMethod.GET))
					.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-jwt-token"))
					.andExpect(header("X-Request-Id", "req-media-123"))
					.andExpect(headerDoesNotExist("X-User-Id"))
					.andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
		}

		try {
			assertThat(client.isGroupMember(groupId, ownerId)).isTrue();
			assertThat(client.isGroupMember(groupId, memberId)).isTrue();
			assertThat(client.isGroupMember(groupId, nonMemberId)).isFalse();
			mockServer.verify();
		} finally {
			RequestContextHolder.resetRequestAttributes();
		}
	}

	@Test
	void maps403And404ToFalse401ToAuthExceptionAnd5xxTimeoutsNetworkToUnavailable() {
		UUID groupId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();

		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.FORBIDDEN));
		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.NOT_FOUND));
		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.UNAUTHORIZED));
		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(req -> {
					throw new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout"));
				});
		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(req -> {
					throw new ResourceAccessException("Connection refused");
				});
		mockServer.expect(requestTo("http://circleup-group:8083/api/groups/" + groupId))
				.andRespond(withSuccess("{\"groupId\":\"" + groupId + "\"}", MediaType.APPLICATION_JSON));

		assertThat(client.isGroupMember(groupId, userId)).isFalse();
		assertThat(client.isGroupMember(groupId, userId)).isFalse();
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(InsufficientAuthenticationException.class);
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
		assertThatThrownBy(() -> client.isGroupMember(groupId, userId))
				.isInstanceOf(GroupMembershipUnavailableException.class);

		mockServer.verify();
	}
}
