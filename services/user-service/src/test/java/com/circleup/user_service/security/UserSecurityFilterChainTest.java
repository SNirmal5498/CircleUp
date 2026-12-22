package com.circleup.user_service.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.circleup.user_service.config.SecurityConfig;
import com.circleup.user_service.controller.UserController;
import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.exception.UserAlreadyExistsException;
import com.circleup.user_service.service.UserService;
import com.circleup.user_service.web.GlobalExceptionHandler;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * End-to-end HTTP + Spring Security filter-chain tests.
 *
 * Boots the real {@link SecurityConfig}, Nimbus HS256 {@code JwtDecoder},
 * {@link JwtRoleConverter}, {@link SecurityErrorResponseHandler},
 * {@link UserController}, and {@link GlobalExceptionHandler} without requiring
 * live PostgreSQL or Redis instances.
 */
@SpringJUnitWebConfig(UserSecurityFilterChainTest.TestConfig.class)
@TestPropertySource(properties = {
        "circleup.jwt.secret=" + UserSecurityFilterChainTest.TEST_SECRET,
        "circleup.jwt.issuer=circleup-auth-service",
        "circleup.jwt.token-type=ACCESS",
        "circleup.jwt.type-claim=tokenType",
        "circleup.jwt.roles-claim=roles",
        "circleup.jwt.version-claim=ver",
        "circleup.jwt.clock-skew=60s",
        "circleup.auth.token-version.key-prefix=circleup:auth"
})
class UserSecurityFilterChainTest {

    static final String TEST_SECRET = "filter-chain-test-only-raw-utf8-jwt-secret-key-123456!";
    private static final UUID USER_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID USER_B = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID ADMIN = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserService userService;

    @Autowired
    private StubTokenVersionStore tokenVersionStore;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(userService);
        tokenVersionStore.reset();
        tokenVersionStore.put(USER_A, "1");
        tokenVersionStore.put(USER_B, "1");
        tokenVersionStore.put(ADMIN, "1");

        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private String bearerToken(UUID subject, String role, long version) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("circleup-auth-service")
                .subject(subject.toString())
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now.minusSeconds(5)))
                .expirationTime(Date.from(now.plusSeconds(900)))
                .claim("tokenType", "ACCESS")
                .claim("ver", version)
                .claim("roles", List.of(role))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(TEST_SECRET.getBytes(StandardCharsets.UTF_8)));
        return "Bearer " + jwt.serialize();
    }

    @Test
    void healthEndpointRemainsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void unauthenticatedRequestsReturn401Envelope() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.path").value("/api/users/me"));

        mockMvc.perform(get("/api/users/" + USER_A))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void malformedBearerTokenReturns401InvalidTokenEnvelope() throws Exception {
        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer not-a-valid-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void revokedTokenVersionReturns401TokenRevokedEnvelope() throws Exception {
        tokenVersionStore.put(USER_A, "2");

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    @Test
    void disabledTokenVersionReturns401TokenRevokedEnvelope() throws Exception {
        tokenVersionStore.put(USER_A, "DISABLED");

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    @Test
    void missingTokenVersionKeyReturns401TokenRevokedEnvelope() throws Exception {
        tokenVersionStore.remove(USER_A);

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 0L)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    @Test
    void invalidRedisValueReturns401TokenRevokedEnvelope() throws Exception {
        tokenVersionStore.put(USER_A, "corrupted-value");

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    @Test
    void unavailableRedisReturns503AuthRevocationUnavailableEnvelope() throws Exception {
        tokenVersionStore.failWithUnavailable();

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().doesNotExist("WWW-Authenticate"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"))
                .andExpect(jsonPath("$.code").value("AUTH_REVOCATION_UNAVAILABLE"));
    }

    @Test
    void getMeReturnsCurrentAuthenticatedUserProfile() throws Exception {
        when(userService.getUserById(USER_A.toString()))
                .thenReturn(new UserResponseDTO(USER_A.toString(), "Alice", "alice@example.com", null, null));

        mockMvc.perform(get("/api/users/me")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER_A.toString()))
                .andExpect(jsonPath("$.fullName").value("Alice"));
    }

    @Test
    void authenticatedUserCanReadAnotherProfile() throws Exception {
        when(userService.getUserById(USER_B.toString()))
                .thenReturn(new UserResponseDTO(USER_B.toString(), "Bob", "bob@example.com", "hi", null));

        mockMvc.perform(get("/api/users/" + USER_B)
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER_B.toString()));
    }

    @Test
    void postCreatesProfileUsingJwtSubAndIgnoresClientUserId() throws Exception {
        when(userService.createUser(eq(USER_A.toString()), any(UserCreateRequestDTO.class)))
                .thenReturn(new UserResponseDTO(USER_A.toString(), "Alice", "alice@example.com", null, null));

        String body = """
                {
                  "userId": "%s",
                  "fullName": "Alice",
                  "email": "alice@example.com"
                }
                """.formatted(USER_B);

        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(USER_A.toString()));

        verify(userService).createUser(eq(USER_A.toString()), any(UserCreateRequestDTO.class));
    }

    @Test
    void duplicateProfileCreationReturns409() throws Exception {
        when(userService.createUser(eq(USER_A.toString()), any(UserCreateRequestDTO.class)))
                .thenThrow(new UserAlreadyExistsException(USER_A.toString()));

        String body = """
                {
                  "fullName": "Alice",
                  "email": "alice@example.com"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_ALREADY_EXISTS"));
    }

    @Test
    void userACanUpdateOwnProfile() throws Exception {
        when(userService.updateUser(eq(USER_A.toString()), any(UserUpdateRequestDTO.class)))
                .thenReturn(new UserResponseDTO(USER_A.toString(), "Alice New", "alice@example.com", null, null));

        mockMvc.perform(put("/api/users/" + USER_A)
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Alice New\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Alice New"));
    }

    @Test
    void userACannotUpdateUserBProfile() throws Exception {
        mockMvc.perform(put("/api/users/" + USER_B)
                        .header("Authorization", bearerToken(USER_A, "ROLE_USER", 1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Hacked\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verify(userService, never()).updateUser(any(), any());
    }

    @Test
    void adminCanUpdateUserBProfile() throws Exception {
        when(userService.updateUser(eq(USER_B.toString()), any(UserUpdateRequestDTO.class)))
                .thenReturn(new UserResponseDTO(USER_B.toString(), "Bob By Admin", "bob@example.com", null, null));

        mockMvc.perform(put("/api/users/" + USER_B)
                        .header("Authorization", bearerToken(ADMIN, "ROLE_ADMIN", 1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Bob By Admin\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Bob By Admin"));
    }

    @Test
    void mixedCaseUuidSubjectIsNormalizedForMeAndOwnershipChecks() throws Exception {
        UUID mixedUuid = UUID.fromString("11111111-AAAA-BBBB-CCCC-222222222222");
        String lower = mixedUuid.toString();
        String upper = lower.toUpperCase(java.util.Locale.ROOT);
        tokenVersionStore.put(mixedUuid, "1");

        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("circleup-auth-service")
                .subject(upper)
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now.minusSeconds(5)))
                .expirationTime(Date.from(now.plusSeconds(900)))
                .claim("tokenType", "ACCESS")
                .claim("ver", 1L)
                .claim("roles", List.of("ROLE_USER"))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(TEST_SECRET.getBytes(StandardCharsets.UTF_8)));
        String header = "Bearer " + jwt.serialize();

        when(userService.getUserById(lower))
                .thenReturn(new UserResponseDTO(lower, "Case Test", "case@example.com", null, null));
        when(userService.updateUser(eq(lower), any(UserUpdateRequestDTO.class)))
                .thenReturn(new UserResponseDTO(lower, "Case Updated", "case@example.com", null, null));

        mockMvc.perform(get("/api/users/me").header("Authorization", header))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(lower));

        mockMvc.perform(put("/api/users/" + lower)
                        .header("Authorization", header)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Case Updated\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Case Updated"));
    }

    static class StubTokenVersionStore implements TokenVersionStore {
        private final Map<UUID, String> values = new ConcurrentHashMap<>();
        private volatile boolean failUnavailable;

        void reset() {
            values.clear();
            failUnavailable = false;
        }

        void put(UUID userId, String value) {
            values.put(userId, value);
        }

        void remove(UUID userId) {
            values.remove(userId);
        }

        void failWithUnavailable() {
            failUnavailable = true;
        }

        @Override
        public Optional<String> getTokenVersionValue(UUID userId) {
            if (failUnavailable) {
                throw new TokenVersionCheckUnavailableException("Simulated Redis outage");
            }
            return Optional.ofNullable(values.get(userId));
        }
    }

    @RestController
    static class HealthStubController {
        @GetMapping("/actuator/health")
        Map<String, String> health() {
            return Map.of("status", "UP");
        }
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, UserController.class, GlobalExceptionHandler.class, HealthStubController.class})
    static class TestConfig {
        @Bean
        UserService userService() {
            return Mockito.mock(UserService.class);
        }

        @Bean
        StubTokenVersionStore tokenVersionStore() {
            return new StubTokenVersionStore();
        }
    }
}
