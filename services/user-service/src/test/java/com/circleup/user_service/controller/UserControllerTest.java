package com.circleup.user_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.exception.EmailAlreadyInUseException;
import com.circleup.user_service.exception.UserNotFoundException;
import com.circleup.user_service.service.UserService;
import com.circleup.user_service.web.GlobalExceptionHandler;

/**
 * HTTP-layer tests using standalone MockMvc: real routing, real JSON (de)-
 * serialization, real bean validation and the real exception handler run,
 * while the business layer is mocked. No Spring context or database is started.
 */
class UserControllerTest {

    private UserService userService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        userService = Mockito.mock(UserService.class);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders.standaloneSetup(new UserController(userService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    private UserResponseDTO sampleDto(String userId) {
        return new UserResponseDTO(userId, "Alice", "alice@example.com", "bio", "img.png");
    }

    @Test
    void getUserReturns200WithDtoFields() throws Exception {
        when(userService.getUserById("u1")).thenReturn(sampleDto("u1"));

        mockMvc.perform(get("/api/users/u1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("u1"))
                .andExpect(jsonPath("$.fullName").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@example.com"));
    }

    @Test
    void getUserReturnsEnvelope404WhenMissing() throws Exception {
        when(userService.getUserById("missing")).thenThrow(new UserNotFoundException("missing"));

        mockMvc.perform(get("/api/users/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void createUserReturns201WithBody() throws Exception {
        when(userService.createUser(any(UserCreateRequestDTO.class)))
                .thenReturn(sampleDto("new-id"));

        String body = """
                {
                  "fullName": "Alice",
                  "email": "alice@example.com",
                  "bio": "bio",
                  "profileImage": "img.png"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value("new-id"));
    }

    @Test
    void createUserPreservesExplicitAuthUserIdFromJson() throws Exception {
        when(userService.createUser(eq(new UserCreateRequestDTO(
                "203ebde0-6f11-41eb-a3bc-000000000000", "Alice", "alice@example.com", null, null))))
                .thenReturn(sampleDto("203ebde0-6f11-41eb-a3bc-000000000000"));

        String body = """
                {
                  "userId": "203ebde0-6f11-41eb-a3bc-000000000000",
                  "fullName": "Alice",
                  "email": "alice@example.com"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value("203ebde0-6f11-41eb-a3bc-000000000000"));
    }

    @Test
    void createUserRejectsInvalidEmailWith400Envelope() throws Exception {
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
        when(userService.createUser(any(UserCreateRequestDTO.class)))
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
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
    }

    @Test
    void updateUserReturns200WithUpdatedBody() throws Exception {
        when(userService.updateUser(eq("u1"), any(UserUpdateRequestDTO.class)))
                .thenReturn(new UserResponseDTO("u1", "Alice Updated",
                        "alice@example.com", "bio", "img.png"));

        String body = """
                {
                  "fullName": "Alice Updated"
                }
                """;

        mockMvc.perform(put("/api/users/u1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Alice Updated"));
    }

    @Test
    void updateUserRejectsOverlongFieldWith400() throws Exception {
        String tooLong = "x".repeat(300);
        String body = """
                { "fullName": "%s" }
                """.formatted(tooLong);

        mockMvc.perform(put("/api/users/u1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
