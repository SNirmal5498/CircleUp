package com.circleup.user_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserAlreadyExistsException;
import com.circleup.user_service.exception.UserNotFoundException;
import com.circleup.user_service.service.UserService;
import com.circleup.user_service.web.GlobalExceptionHandler;

/**
 * HTTP-layer tests using standalone MockMvc: real routing, real JSON (de)-
 * serialization, real bean validation and the real exception handler run,
 * while the business layer is mocked. Security filter-chain enforcement is
 * tested separately in UserSecurityFilterChainTest.
 */
class UserControllerTest {

    private static final String USER_A = "11111111-1111-1111-1111-111111111111";
    private static final String USER_B = "22222222-2222-2222-2222-222222222222";

    private UserService userService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        userService = Mockito.mock(UserService.class);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setValidator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private JwtAuthenticationToken authToken(String subject, String role) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token-value")
                .header("alg", "HS256")
                .issuer("circleup-auth-service")
                .subject(subject)
                .jti(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .claim("tokenType", "ACCESS")
                .claim("ver", 1L)
                .claim("roles", List.of(role))
                .build();
        return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority(role)), subject);
    }

    private void authenticateAs(String subject, String role) {
        SecurityContextHolder.getContext().setAuthentication(authToken(subject, role));
    }

    private UserResponseDTO sampleDto(String userId) {
        return new UserResponseDTO(userId, "Alice", "alice@example.com", "bio", "img.png");
    }

    @Test
    void getMeReturnsAuthenticatedUserProfile() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        when(userService.getUserById(USER_A)).thenReturn(sampleDto(USER_A));

        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER_A))
                .andExpect(jsonPath("$.fullName").value("Alice"));
    }

    @Test
    void getUserReturns200WithDtoFields() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        when(userService.getUserById(USER_B)).thenReturn(sampleDto(USER_B));

        mockMvc.perform(get("/api/users/" + USER_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER_B))
                .andExpect(jsonPath("$.fullName").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@example.com"));
    }

    @Test
    void getUserReturnsEnvelope404WhenMissing() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        when(userService.getUserById("missing")).thenThrow(new UserNotFoundException("missing"));

        mockMvc.perform(get("/api/users/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void createUserDerivesUserIdFromJwtSubject() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        when(userService.createUser(eq(USER_A), any(UserCreateRequestDTO.class)))
                .thenReturn(sampleDto(USER_A));

        String body = """
                {
                  "userId": "%s",
                  "fullName": "Alice",
                  "email": "alice@example.com",
                  "bio": "bio",
                  "profileImage": "img.png"
                }
                """.formatted(USER_B);

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(USER_A));

        verify(userService).createUser(eq(USER_A), any(UserCreateRequestDTO.class));
    }

    @Test
    void createUserReturns409ForDuplicateProfileId() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        when(userService.createUser(eq(USER_A), any(UserCreateRequestDTO.class)))
                .thenThrow(new UserAlreadyExistsException(USER_A));

        String body = """
                {
                  "fullName": "Alice",
                  "email": "alice@example.com"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_ALREADY_EXISTS"));
    }

    @Test
    void createUserRejectsInvalidEmailWith400Envelope() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        String body = """
                {
                  "fullName": "Alice",
                  "email": "not-an-email"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void createUserRejectsBlankNameWith400Envelope() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        String body = """
                {
                  "fullName": "",
                  "email": "alice@example.com"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void createUserReturns409ForDuplicateEmail() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        when(userService.createUser(eq(USER_A), any(UserCreateRequestDTO.class)))
                .thenThrow(new EmailAlreadyInUseException("alice@example.com"));

        String body = """
                {
                  "fullName": "Alice",
                  "email": "alice@example.com"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_IN_USE"));
    }

    @Test
    void createUserRejectsMalformedJsonWith400() throws Exception {
        authenticateAs(USER_A, "ROLE_USER");
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
    }

    @Test
    void updateOwnProfileReturns200WithUpdatedBody() throws Exception {
        JwtAuthenticationToken auth = authToken(USER_A, "ROLE_USER");
        when(userService.updateUser(eq(USER_A), any(UserUpdateRequestDTO.class)))
                .thenReturn(new UserResponseDTO(USER_A, "Alice Updated",
                        "alice@example.com", "bio", "img.png"));

        String body = """
                {
                  "fullName": "Alice Updated"
                }
                """;

        mockMvc.perform(put("/api/users/" + USER_A)
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Alice Updated"));
    }

    @Test
    void updateAnotherUsersProfileReturns403ForRegularUser() throws Exception {
        JwtAuthenticationToken auth = authToken(USER_A, "ROLE_USER");

        String body = """
                {
                  "fullName": "Hijacked Name"
                }
                """;

        mockMvc.perform(put("/api/users/" + USER_B)
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verify(userService, never()).updateUser(any(), any());
    }

    @Test
    void updateAnotherUsersProfileReturns200ForAdmin() throws Exception {
        JwtAuthenticationToken adminAuth = authToken(USER_A, "ROLE_ADMIN");
        when(userService.updateUser(eq(USER_B), any(UserUpdateRequestDTO.class)))
                .thenReturn(new UserResponseDTO(USER_B, "Updated By Admin",
                        "bob@example.com", "bio", "img.png"));

        String body = """
                {
                  "fullName": "Updated By Admin"
                }
                """;

        mockMvc.perform(put("/api/users/" + USER_B)
                        .principal(adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Updated By Admin"));
    }

    @Test
    void updateUserRejectsOverlongFieldWith400() throws Exception {
        JwtAuthenticationToken auth = authToken(USER_A, "ROLE_USER");
        String tooLong = "x".repeat(300);
        String body = """
                { "fullName": "%s" }
                """.formatted(tooLong);

        mockMvc.perform(put("/api/users/" + USER_A)
                        .principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
