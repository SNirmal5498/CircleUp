package com.circleup.event.security;

import com.circleup.event.config.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class SecurityRevocationOutageTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JwtProperties jwtProperties;

	@MockitoBean
	private AccessTokenVersionStore tokenVersionStore;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void returns503WhenRedisRevocationStoreIsUnavailable() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID groupId = UUID.randomUUID();
		when(tokenVersionStore.validateTokenVersion(userId, 1L))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);

		String token = issueJwt(userId, 1L);

		mockMvc.perform(get("/api/events/group/{groupId}", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(503))
				.andExpect(jsonPath("$.error").value("AUTH_REVOCATION_UNAVAILABLE"));
	}

	private String issueJwt(UUID userId, long version) {
		Instant now = Instant.now();
		return TestJwtHelper.buildToken(
				jwtProperties.getSecret(),
				jwtProperties.getIssuer(),
				userId.toString(),
				"ACCESS",
				List.of("ROLE_USER"),
				version,
				now,
				now.plus(Duration.ofMinutes(15))
		);
	}
}
