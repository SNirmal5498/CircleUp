package com.circleup.group_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import com.circleup.group_service.dto.InvitationActionRequestDTO;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.exception.InvalidInvitationStateException;
import com.circleup.group_service.exception.InvitationNotFoundException;
import com.circleup.group_service.service.InvitationService;
import com.circleup.group_service.web.GlobalExceptionHandler;

/** HTTP-layer tests for invitation endpoints using standalone MockMvc. */
class InvitationControllerTest {

    private InvitationService invitationService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        invitationService = Mockito.mock(InvitationService.class);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders
                .standaloneSetup(new InvitationController(invitationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    private InvitationResponseDTO invitation(String invitationId, String status) {
        return new InvitationResponseDTO(invitationId, "g1", "invitee-1", "owner-1",
                status, Instant.parse("2026-12-18T04:00:00Z"));
    }

    @Test
    void createInvitationReturns201() throws Exception {
        when(invitationService.createInvitation(eq("g1"), any(InvitationCreateRequestDTO.class)))
                .thenReturn(invitation("i1", "PENDING"));

        String body = """
                { "inviteeUserId": "invitee-1", "invitedByUserId": "owner-1" }
                """;

        mockMvc.perform(post("/api/groups/g1/invitations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void createInvitationRejectsMissingInviteeWith400() throws Exception {
        String body = """
                { "invitedByUserId": "owner-1" }
                """;

        mockMvc.perform(post("/api/groups/g1/invitations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void getInvitationReturns200() throws Exception {
        when(invitationService.getInvitationById("i1"))
                .thenReturn(invitation("i1", "PENDING"));

        mockMvc.perform(get("/api/invitations/i1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invitationId").value("i1"));
    }

    @Test
    void getInvitationReturns404Envelope() throws Exception {
        when(invitationService.getInvitationById("missing"))
                .thenThrow(new InvitationNotFoundException("missing"));

        mockMvc.perform(get("/api/invitations/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVITATION_NOT_FOUND"));
    }

    @Test
    void acceptInvitationReturns200WithAcceptedStatus() throws Exception {
        when(invitationService.acceptInvitation(eq("i1"), any(InvitationActionRequestDTO.class)))
                .thenReturn(invitation("i1", "ACCEPTED"));

        String body = """
                { "actingUserId": "invitee-1" }
                """;

        mockMvc.perform(post("/api/invitations/i1/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
    }

    @Test
    void acceptInvitationForWrongUserReturns409Envelope() throws Exception {
        when(invitationService.acceptInvitation(eq("i1"), any(InvitationActionRequestDTO.class)))
                .thenThrow(new InvalidInvitationStateException(
                        "Only the invited user can respond to this invitation"));

        String body = """
                { "actingUserId": "someone-else" }
                """;

        mockMvc.perform(post("/api/invitations/i1/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_INVITATION_STATE"));
    }

    @Test
    void rejectInvitationReturns200WithDeclinedStatus() throws Exception {
        when(invitationService.rejectInvitation(eq("i1"), any(InvitationActionRequestDTO.class)))
                .thenReturn(invitation("i1", "DECLINED"));

        String body = """
                { "actingUserId": "invitee-1" }
                """;

        mockMvc.perform(post("/api/invitations/i1/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));
    }
}
