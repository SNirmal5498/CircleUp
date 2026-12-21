package com.circleup.media.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NonLocalDevSwaggerSecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void swaggerAndApiEndpointsRequireAuthenticationOutsideLocalDev() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/swagger-ui/index.html"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/media/albums/{albumId}", UUID.randomUUID()))
				.andExpect(status().isUnauthorized());
	}
}
