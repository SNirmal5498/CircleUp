package com.circleup.group_service.integration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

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

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.security.AccessTokenVersionStore;
import com.circleup.group_service.service.GroupService;
import com.circleup.group_service.service.InvitationService;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * Full-stack authorization, archived-group enforcement, invitation state machine,
 * and input-validation negative tests through Spring Security and Flyway/H2.
 */
@SpringBootTest
@ActiveProfiles("test")
class GroupSecurityAndNegativeIntegrationTest {

    private static final String TEST_SECRET = "test-group-service-jwt-secret-key-at-least-32-bytes-long";
    private static final SecretKey TEST_KEY = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
    private static final String ISSUER = "circleup-auth-service";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private GroupService groupService;

    @Autowired
    private InvitationService invitationService;

    @MockitoBean
    private AccessTokenVersionStore tokenVersionStore;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        when(tokenVersionStore.validateTokenVersion(any(UUID.class), anyLong()))
                .thenReturn(AccessTokenVersionStore.ValidationStatus.VALID);
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private String bearerFor(String userId) {
        String token = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .subject(userId)
                .claim("tokenType", "ACCESS")
                .claim("roles", List.of("ROLE_USER"))
                .claim("ver", 1L)
                .issuedAt(Date.from(Instant.now().minusSeconds(60)))
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(TEST_KEY, Jwts.SIG.HS256)
                .compact();
        return "Bearer " + token;
    }

    @Test
    void nonMemberAndMemberAuthorizationBoundariesAreEnforced() throws Exception {
        String owner = UUID.randomUUID().toString();
        String member = UUID.randomUUID().toString();
        String outsider = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();

        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("AuthzGroup", "d"), owner);
        InvitationResponseDTO memberInvite = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(member), owner);
        invitationService.acceptInvitation(memberInvite.invitationId(), member);

        InvitationResponseDTO pending = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(invitee), owner);

        // Outsider cannot read group, list members, or leave
        mockMvc.perform(get("/api/groups/" + group.groupId()).header(HttpHeaders.AUTHORIZATION, bearerFor(outsider)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GROUP_OPERATION_FORBIDDEN"));
        mockMvc.perform(get("/api/groups/" + group.groupId() + "/members").header(HttpHeaders.AUTHORIZATION, bearerFor(outsider)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GROUP_OPERATION_FORBIDDEN"));
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/leave").header(HttpHeaders.AUTHORIZATION, bearerFor(outsider)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GROUP_OPERATION_FORBIDDEN"));

        // Ordinary member cannot update, archive, invite, cancel, change role, or remove owner
        mockMvc.perform(put("/api/groups/" + group.groupId())
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hacked\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/archive")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(member)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":\"" + outsider + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(member)))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/groups/" + group.groupId() + "/members/" + member + "/role")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OWNER\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/groups/" + group.groupId() + "/members/" + owner)
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(member)))
                .andExpect(status().isForbidden());

        // Outsider cannot view, accept, reject, or cancel another user's invitation
        mockMvc.perform(get("/api/invitations/" + pending.invitationId())
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(outsider)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(outsider)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(outsider)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(outsider)))
                .andExpect(status().isForbidden());

        // Invitee cannot cancel; owner cannot accept or reject
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(invitee)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isForbidden());
    }

    @Test
    void archivedGroupRejectsMutationsAndCancelsPendingInvitations() throws Exception {
        String owner = UUID.randomUUID().toString();
        String member = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();

        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("ArchiveTest", "d"), owner);
        InvitationResponseDTO mInv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(member), owner);
        invitationService.acceptInvitation(mInv.invitationId(), member);

        InvitationResponseDTO pending = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(invitee), owner);

        // Archive succeeds and cancels pending invite
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/archive")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        mockMvc.perform(get("/api/invitations/" + pending.invitationId())
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(invitee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // All subsequent mutations fail closed
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/archive")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        mockMvc.perform(put("/api/groups/" + group.groupId())
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        mockMvc.perform(patch("/api/groups/" + group.groupId() + "/members/" + member + "/role")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OWNER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        mockMvc.perform(delete("/api/groups/" + group.groupId() + "/members/" + member)
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/leave")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(member)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        mockMvc.perform(post("/api/invitations/" + pending.invitationId() + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(invitee)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_INVITATION_STATE"));
    }

    @Test
    void validationBadRequestsDuplicatesAndLastOwnerRulesReturnCorrectErrors() throws Exception {
        String owner = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();

        String longName = "a".repeat(256);
        String longDesc = "b".repeat(2001);

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \",\"description\":\"d\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + longName + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Valid\",\"description\":\"" + longDesc + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

        // Non-existent group and invitation -> 404
        mockMvc.perform(get("/api/groups/does-not-exist").header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
        mockMvc.perform(get("/api/invitations/does-not-exist").header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVITATION_NOT_FOUND"));

        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("Rules", "d"), owner);

        // Blank name on update -> 400
        mockMvc.perform(put("/api/groups/" + group.groupId())
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Invalid role -> 400
        mockMvc.perform(patch("/api/groups/" + group.groupId() + "/members/" + owner + "/role")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_MEMBER_ROLE"));

        // Non-existent member -> 404
        mockMvc.perform(delete("/api/groups/" + group.groupId() + "/members/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));

        // Last owner cannot demote, remove, or leave -> 409
        mockMvc.perform(patch("/api/groups/" + group.groupId() + "/members/" + owner + "/role")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MEMBER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER_PROTECTED"));
        mockMvc.perform(delete("/api/groups/" + group.groupId() + "/members/" + owner)
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER_PROTECTED"));
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/leave")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER_PROTECTED"));

        // Blank inviteeUserId -> 400
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // Duplicate pending invitation -> 409
        InvitationResponseDTO inv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(invitee), owner);
        mockMvc.perform(post("/api/groups/" + group.groupId() + "/invitations")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteeUserId\":\"" + invitee + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_INVITATION"));

        // Declined invitation cannot be accepted -> 409
        mockMvc.perform(post("/api/invitations/" + inv.invitationId() + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(invitee)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));
        mockMvc.perform(post("/api/invitations/" + inv.invitationId() + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(invitee)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_INVITATION_STATE"));
    }
}
