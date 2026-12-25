package com.circleup.call.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpGroupMembershipClientTest {

	private MockRestServiceServer mockServer;
	private HttpGroupMembershipClient client;
	private final UUID groupId = UUID.randomUUID();
	private final UUID userId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("http://group-service:8083");
		mockServer = MockRestServiceServer.bindTo(builder).build();
		client = new HttpGroupMembershipClient(builder.build());
	}

	@Test
	void returnsTrueForMemberAndFalseForNonMember() {
		mockServer.expect(requestTo("http://group-service:8083/api/groups/" + groupId))
				.andRespond(withSuccess("""
						{"groupId":"%s","members":[{"userId":"%s","role":"MEMBER"}]}
						""".formatted(groupId, userId), MediaType.APPLICATION_JSON));
		assertTrue(client.isGroupMember(groupId, userId));

		mockServer.reset();
		mockServer.expect(requestTo("http://group-service:8083/api/groups/" + groupId))
				.andRespond(withSuccess("""
						{"groupId":"%s","members":[{"userId":"%s","role":"OWNER"}]}
						""".formatted(groupId, UUID.randomUUID()), MediaType.APPLICATION_JSON));
		assertFalse(client.isGroupMember(groupId, userId));
	}

	@Test
	void maps403And404ToFalseAnd401ToAuthExceptionAnd503ToUnavailable() {
		mockServer.expect(requestTo("http://group-service:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.FORBIDDEN));
		assertFalse(client.isGroupMember(groupId, userId));

		mockServer.reset();
		mockServer.expect(requestTo("http://group-service:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.NOT_FOUND));
		assertFalse(client.isGroupMember(groupId, userId));

		mockServer.reset();
		mockServer.expect(requestTo("http://group-service:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.UNAUTHORIZED));
		assertThrows(InsufficientAuthenticationException.class, () -> client.isGroupMember(groupId, userId));

		mockServer.reset();
		mockServer.expect(requestTo("http://group-service:8083/api/groups/" + groupId))
				.andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
		assertThrows(GroupMembershipUnavailableException.class, () -> client.isGroupMember(groupId, userId));
	}
}
