package com.circleup.group_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupMemberDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.GroupSummaryDTO;
import com.circleup.group_service.dto.GroupUpdateRequestDTO;
import com.circleup.group_service.exception.GroupNotFoundException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.service.GroupService;
import com.circleup.group_service.web.GlobalExceptionHandler;

/** HTTP-layer tests for group endpoints using standalone MockMvc (no context, no DB). */
class GroupControllerTest {

    private GroupService groupService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        groupService = Mockito.mock(GroupService.class);

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mockMvc = MockMvcBuilders.standaloneSetup(new GroupController(groupService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    private GroupResponseDTO sampleGroup(String groupId) {
        return new GroupResponseDTO(groupId, "Hiking Club", "desc", "owner-1",
                Instant.parse("2026-12-18T04:00:00Z"),
                List.of(new GroupMemberDTO("owner-1", "OWNER",
                        Instant.parse("2026-12-18T04:00:00Z"))));
    }

    @Test
    void createGroupReturns201WithMembers() throws Exception {
        when(groupService.createGroup(any(GroupCreateRequestDTO.class)))
                .thenReturn(sampleGroup("g1"));

        String body = """
                {
                  "name": "Hiking Club",
                  "description": "desc",
                  "createdByUserId": "owner-1"
                }
                """;

        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.groupId").value("g1"))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"));
    }

    @Test
    void createGroupRejectsBlankNameWith400() throws Exception {
        String body = """
                { "name": "", "createdByUserId": "owner-1" }
                """;

        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void createGroupRejectsMissingCallerIdWith400() throws Exception {
        String body = """
                { "name": "Hiking Club" }
                """;

        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void getGroupReturns200WithMembers() throws Exception {
        when(groupService.getGroupById("g1")).thenReturn(sampleGroup("g1"));

        mockMvc.perform(get("/api/groups/g1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value("g1"))
                .andExpect(jsonPath("$.members[0].userId").value("owner-1"));
    }

    @Test
    void getGroupReturnsEnvelope404() throws Exception {
        when(groupService.getGroupById("missing"))
                .thenThrow(new GroupNotFoundException("missing"));

        mockMvc.perform(get("/api/groups/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
    }

    @Test
    void listGroupsReturnsSummaries() throws Exception {
        when(groupService.listGroupsForMember("user-1"))
                .thenReturn(List.of(new GroupSummaryDTO("g1", "Hiking Club", "desc",
                        "owner-1", Instant.parse("2026-12-18T04:00:00Z"))));

        mockMvc.perform(get("/api/groups").param("memberUserId", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].groupId").value("g1"));
    }

    @Test
    void updateGroupReturns200() throws Exception {
        when(groupService.updateGroup(eq("g1"), any(GroupUpdateRequestDTO.class)))
                .thenReturn(sampleGroup("g1"));

        String body = """
                { "name": "New Name", "requestingUserId": "owner-1" }
                """;

        mockMvc.perform(put("/api/groups/g1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value("g1"));
    }

    @Test
    void updateGroupByNonOwnerReturns403Envelope() throws Exception {
        when(groupService.updateGroup(eq("g1"), any(GroupUpdateRequestDTO.class)))
                .thenThrow(new GroupOperationForbiddenException("Only the group owner may update the group"));

        String body = """
                { "name": "New Name", "requestingUserId": "member-1" }
                """;

        mockMvc.perform(put("/api/groups/g1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GROUP_OPERATION_FORBIDDEN"));
    }
}
