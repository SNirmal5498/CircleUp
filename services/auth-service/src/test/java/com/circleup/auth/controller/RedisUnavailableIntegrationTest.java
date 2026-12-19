package com.circleup.auth.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RedisUnavailableIntegrationTest {

	@Nested
	@SpringBootTest(properties = {
			"circleup.test.redis.embedded=false",
			"spring.data.redis.host=127.0.0.1",
			"spring.data.redis.port=63999",
			"spring.data.redis.timeout=250ms",
			"spring.data.redis.connect-timeout=250ms",
			"circleup.rate-limit.failure-policy=FAIL_CLOSED"
	})
	@ActiveProfiles("test")
	class FailClosedWhenRedisDownTest {

		@Autowired
		private WebApplicationContext context;

		private MockMvc mockMvc;

		@BeforeEach
		void setUp() {
			mockMvc = MockMvcBuilders.webAppContextSetup(context)
					.apply(springSecurity())
					.build();
		}

		@Test
		void registerAndLoginReturn503WithoutLeakingInternalDetailsWhenRedisIsUnavailable() throws Exception {
			String body = """
					{
					  "email": "outage@circleup.local",
					  "password": "StrongPass123!"
					}
					""";

			mockMvc.perform(post("/api/auth/register")
							.header("X-Request-Id", "req-redis-down-reg")
							.contentType(MediaType.APPLICATION_JSON)
							.content(body))
					.andExpect(status().isServiceUnavailable())
					.andExpect(header().exists(HttpHeaders.RETRY_AFTER))
					.andExpect(jsonPath("$.status").value(503))
					.andExpect(jsonPath("$.error").value("Service Unavailable"))
					.andExpect(jsonPath("$.code").value("RATE_LIMITER_UNAVAILABLE"))
					.andExpect(jsonPath("$.path").value("/api/auth/register"))
					.andExpect(jsonPath("$.correlationId").value("req-redis-down-reg"))
					.andExpect(content().string(not(containsString("63999"))))
					.andExpect(content().string(not(containsString("Lettuce"))));

			mockMvc.perform(post("/api/auth/login")
							.header("X-Request-Id", "req-redis-down-login")
							.contentType(MediaType.APPLICATION_JSON)
							.content(body))
					.andExpect(status().isServiceUnavailable())
					.andExpect(header().exists(HttpHeaders.RETRY_AFTER))
					.andExpect(jsonPath("$.status").value(503))
					.andExpect(jsonPath("$.code").value("RATE_LIMITER_UNAVAILABLE"))
					.andExpect(jsonPath("$.correlationId").value("req-redis-down-login"))
					.andExpect(content().string(not(containsString("63999"))));
		}
	}

	@Nested
	@SpringBootTest(properties = {
			"circleup.test.redis.embedded=false",
			"spring.data.redis.host=127.0.0.1",
			"spring.data.redis.port=63999",
			"spring.data.redis.timeout=250ms",
			"spring.data.redis.connect-timeout=250ms",
			"circleup.rate-limit.failure-policy=FAIL_OPEN"
	})
	@ActiveProfiles("test")
	@Transactional
	class FailOpenWhenRedisDownTest {

		@Autowired
		private WebApplicationContext context;

		private MockMvc mockMvc;

		@BeforeEach
		void setUp() {
			mockMvc = MockMvcBuilders.webAppContextSetup(context)
					.apply(springSecurity())
					.build();
		}

		@Test
		void registerAndLoginProceedWhenConfiguredWithFailOpenPolicy() throws Exception {
			String body = """
					{
					  "email": "failopen@circleup.local",
					  "password": "StrongPass123!"
					}
					""";

			mockMvc.perform(post("/api/auth/register")
							.contentType(MediaType.APPLICATION_JSON)
							.content(body))
					.andExpect(status().isCreated())
					.andExpect(jsonPath("$.accessToken").isNotEmpty());

			mockMvc.perform(post("/api/auth/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content(body))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.accessToken").isNotEmpty());
		}
	}
}
