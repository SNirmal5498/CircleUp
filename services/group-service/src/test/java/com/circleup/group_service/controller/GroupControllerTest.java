package com.circleup.group_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

import com.circleup.group_service.dto.GroupMemberDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.service.GroupService;
import com.circleup.group_service.web.GlobalExceptionHandler;

class GroupControllerTest {

    private static final String CALLER_ID = UUID.randomUUID().toString();
    private GroupService groupService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        groupService = Mockito.mock(GroupService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new GroupController(groupService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private UsernamePasswordAuthenticationToken principal() {
        return new UsernamePasswordAuthenticationToken(
                CALLER_ID, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    @Test
    void createAndGetGroupPreserveExpenseContractAndUseJwtPrincipal() throws Exception {
        GroupResponseDTO dto = new GroupResponseDTO(
                "g1", "Trip", "desc", CALLER_ID, Instant.now(),
                List.of(new GroupMemberDTO(CALLER_ID, "OWNER", Instant.now())),
                "ACTIVE", null, Instant.now());

        when(groupService.createGroup(any(), eq(CALLER_ID))).thenReturn(dto);
        when(groupService.getGroupById("g1", CALLER_ID)).thenReturn(dto);

        mockMvc.perform(post("/api/groups")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Trip\",\"description\":\"desc\",\"createdByUserId\":\"spoofed\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.groupId").value("g1"))
                .andExpect(jsonPath("$.members[0].userId").value(CALLER_ID))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(get("/api/groups/g1").principal(principal()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value("g1"))
                .andExpect(jsonPath("$.members[0].userId").value(CALLER_ID))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"));
    }

    @Test
    void nonMemberGetReturns403AndOwnerActionsWork() throws Exception {
        when(groupService.getGroupById("g2", CALLER_ID))
                .thenThrow(new GroupOperationForbiddenException("You must be a member of this group"));

        mockMvc.perform(get("/api/groups/g2").principal(principal()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GROUP_OPERATION_FORBIDDEN"));

        when(groupService.updateMemberRole("g1", "u2", "OWNER", CALLER_ID))
                .thenReturn(new GroupMemberDTO("u2", "OWNER", Instant.now()));
        mockMvc.perform(patch("/api/groups/g1/members/u2/role")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OWNER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OWNER"));

        mockMvc.perform(delete("/api/groups/g1/members/u2").principal(principal()))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/groups/g1/leave").principal(principal()))
                .andExpect(status().isNoContent());
    }

    @Test
    void dataIntegrityViolationReturns409WithoutLeakingSqlDetails() throws Exception {
        when(groupService.createGroup(any(), eq(CALLER_ID)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                        "ERROR: duplicate key value violates unique constraint uq_secret_detail"));

        mockMvc.perform(post("/api/groups")
                        .principal(principal())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Trip\",\"description\":\"desc\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DATA_CONFLICT"))
                .andExpect(jsonPath("$.message").value("The request conflicts with an existing resource or constraint."));
    }
}
