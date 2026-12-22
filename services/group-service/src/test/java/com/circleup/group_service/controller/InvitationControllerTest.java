package com.circleup.group_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.service.InvitationService;
import com.circleup.group_service.web.GlobalExceptionHandler;

class InvitationControllerTest {

    private static final String CALLER_ID = UUID.randomUUID().toString();
    private InvitationService invitationService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        invitationService = Mockito.mock(InvitationService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new InvitationController(invitationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private UsernamePasswordAuthenticationToken principal() {
        return new UsernamePasswordAuthenticationToken(
                CALLER_ID, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    @Test
    void invitationEndpointsUseAuthenticatedPrincipal() throws Exception {
        String inviteeId = UUID.randomUUID().toString();
        InvitationResponseDTO pending = new InvitationResponseDTO(
                "inv-1", "g1", inviteeId, CALLER_ID, "PENDING", Instant.now(), Instant.now());
        InvitationResponseDTO cancelled = new InvitationResponseDTO(
                "inv-1", "g1", inviteeId, CALLER_ID, "CANCELLED", Instant.now(), Instant.now());

        when(invitationService.createInvitation(eq("g1"), any(), eq(CALLER_ID))).thenReturn(pending);
        when(invitationService.listInvitationsForUser(CALLER_ID, "PENDING")).thenReturn(List.of(pending));
        when(invitationService.cancelInvitation("inv-1", CALLER_ID)).thenReturn(cancelled);

        mockMvc.perform(post("/api/groups/g1/invitations")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":\"" + inviteeId + "\",\"invitedByUserId\":\"spoofed\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(get("/api/invitations?status=PENDING").principal(principal()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].invitationId").value("inv-1"));

        mockMvc.perform(post("/api/invitations/inv-1/cancel").principal(principal()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void createInvitationRejectsMalformedBlankAndNullInviteeUserId() throws Exception {
        mockMvc.perform(post("/api/groups/g1/invitations")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":\"not-a-uuid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("inviteeUserId"))
                .andExpect(jsonPath("$.details[0].message").value("inviteeUserId must be a valid UUID"));

        mockMvc.perform(post("/api/groups/g1/invitations")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/groups/g1/invitations")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/groups/g1/invitations")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
