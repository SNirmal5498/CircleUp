package com.circleup.group_service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.exception.GroupArchivedException;
import com.circleup.group_service.exception.LastOwnerException;
import com.circleup.group_service.security.AccessTokenVersionStore;
import com.circleup.group_service.service.GroupService;
import com.circleup.group_service.service.InvitationService;

/**
 * Verifies Flyway V1+V2 migrations, Hibernate validate, and full group/invitation lifecycle
 * against an isolated H2 database in PostgreSQL compatibility mode.
 */
@SpringBootTest
@ActiveProfiles("test")
class GroupMigrationIntegrationTest {

    @MockitoBean
    private AccessTokenVersionStore tokenVersionStore;

    @Autowired
    private GroupService groupService;

    @Autowired
    private InvitationService invitationService;

    @Test
    void fullLifecycleAndArchiveConstraintsWorkWithFlywayV1AndV2() {
        String owner = UUID.randomUUID().toString();
        String member = UUID.randomUUID().toString();

        GroupResponseDTO created = groupService.createGroup(
                new GroupCreateRequestDTO("Weekend Trip", "Mountains"), owner);
        assertThat(created.status()).isEqualTo("ACTIVE");
        assertThat(created.members()).hasSize(1);

        InvitationResponseDTO invite = invitationService.createInvitation(
                created.groupId(), new InvitationCreateRequestDTO(member), owner);
        InvitationResponseDTO accepted = invitationService.acceptInvitation(invite.invitationId(), member);
        assertThat(accepted.status()).isEqualTo("ACCEPTED");

        assertThat(groupService.listMembers(created.groupId(), member)).hasSize(2);
        assertThatThrownBy(() -> groupService.leaveGroup(created.groupId(), owner))
                .isInstanceOf(LastOwnerException.class);

        GroupResponseDTO archived = groupService.archiveGroup(created.groupId(), owner);
        assertThat(archived.status()).isEqualTo("ARCHIVED");
        assertThatThrownBy(() -> invitationService.createInvitation(
                created.groupId(), new InvitationCreateRequestDTO(UUID.randomUUID().toString()), owner))
                .isInstanceOf(GroupArchivedException.class);
    }
}
