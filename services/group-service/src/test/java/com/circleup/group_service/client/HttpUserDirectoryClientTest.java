package com.circleup.group_service.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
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
}
