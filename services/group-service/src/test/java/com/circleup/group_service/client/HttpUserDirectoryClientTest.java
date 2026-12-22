package com.circleup.group_service.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.circleup.group_service.exception.UserServiceUnavailableException;

class HttpUserDirectoryClientTest {

    private MockRestServiceServer mockServer;
    private HttpUserDirectoryClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://circleup-user:8081");
        mockServer = MockRestServiceServer.bindTo(builder).build();
        client = new HttpUserDirectoryClient(builder.build());
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void returnsTrueOn200FalseOn404AndFailsClosedOn5xxAndTimeout() {
        String userId = UUID.randomUUID().toString();
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer test-jwt");
        req.addHeader("X-Request-Id", "req-grp-1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        try {
            mockServer.expect(requestTo("http://circleup-user:8081/api/users/" + userId))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-jwt"))
                    .andExpect(header("X-Request-Id", "req-grp-1"))
                    .andRespond(withSuccess());
            mockServer.expect(requestTo("http://circleup-user:8081/api/users/" + userId))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND));
            mockServer.expect(requestTo("http://circleup-user:8081/api/users/" + userId))
                    .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
            mockServer.expect(requestTo("http://circleup-user:8081/api/users/" + userId))
                    .andRespond(r -> {
                        throw new ResourceAccessException("timed out", new SocketTimeoutException("timeout"));
                    });

            assertThat(client.userExists(userId)).isTrue();
            assertThat(client.userExists(userId)).isFalse();
            assertThatThrownBy(() -> client.userExists(userId))
                    .isInstanceOf(UserServiceUnavailableException.class);
            assertThatThrownBy(() -> client.userExists(userId))
                    .isInstanceOf(UserServiceUnavailableException.class);

            mockServer.verify();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void batchDisplayNameLookupReturnsNamesAndFallsBackToEmptyOnFailure() {
        String id1 = UUID.randomUUID().toString();
        String id2 = UUID.randomUUID().toString();
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer test-jwt");
        req.addHeader("X-Request-Id", "req-batch-1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));

        try {
            mockServer.expect(requestTo("http://circleup-user:8081/api/users/batch"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-jwt"))
                    .andExpect(header("X-Request-Id", "req-batch-1"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andRespond(withSuccess(
                            "[{\"userId\":\"" + id1 + "\",\"fullName\":\"Alice Johnson\"},"
                                    + "{\"userId\":\"" + id2 + "\",\"fullName\":\"   \"}]",
                            MediaType.APPLICATION_JSON));
            mockServer.expect(requestTo("http://circleup-user:8081/api/users/batch"))
                    .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
            mockServer.expect(requestTo("http://circleup-user:8081/api/users/batch"))
                    .andRespond(r -> {
                        throw new ResourceAccessException("timed out", new SocketTimeoutException("timeout"));
                    });

            Map<String, String> names = client.findDisplayNamesByUserIds(List.of(id1, id2, id1));
            assertThat(names).containsExactlyEntriesOf(Map.of(id1, "Alice Johnson"));
            assertThat(client.findDisplayNamesByUserIds(List.of(id1))).isEmpty();
            assertThat(client.findDisplayNamesByUserIds(List.of(id1))).isEmpty();
            assertThat(client.findDisplayNamesByUserIds(List.of())).isEmpty();
            mockServer.verify();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
