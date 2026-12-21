package com.circleup.group_service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.exception.InvalidInvitationStateException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.InvitationRepository;
import com.circleup.group_service.security.AccessTokenVersionStore;
import com.circleup.group_service.service.GroupService;
import com.circleup.group_service.service.InvitationService;

/**
 * Verifies concurrent last-owner invariants and leave-vs-remove consistency under
 * Group-row pessimistic write locks (H2 PostgreSQL-mode).
 */
@SpringBootTest
@ActiveProfiles("test")
class GroupOwnershipConcurrencyIntegrationTest {

    @MockitoBean
    private AccessTokenVersionStore tokenVersionStore;

    @Autowired
    private GroupService groupService;

    @Autowired
    private InvitationService invitationService;

    @Autowired
    private GroupMembershipRepository membershipRepository;

    @Autowired
    private InvitationRepository invitationRepository;

    private record TwoWayOutcome(int successes, int failures) {
    }

    private String createTwoOwnerGroup(String owner1, String owner2) {
        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("Owners", "d"), owner1);
        InvitationResponseDTO inv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(owner2), owner1);
        invitationService.acceptInvitation(inv.invitationId(), owner2);
        groupService.updateMemberRole(group.groupId(), owner2, GroupService.ROLE_OWNER, owner1);
        return group.groupId();
    }

    private TwoWayOutcome runTwoWay(Runnable r1, Runnable r2) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Void>> futures = List.of(r1, r2).stream()
                    .map(task -> pool.submit((Callable<Void>) () -> {
                        ready.countDown();
                        start.await();
                        try {
                            task.run();
                            ok.incrementAndGet();
                        } catch (RuntimeException ex) {
                            fail.incrementAndGet();
                        }
                        return null;
                    }))
                    .toList();
            ready.await();
            start.countDown();
            for (Future<Void> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        return new TwoWayOutcome(ok.get(), fail.get());
    }

    @Test
    void concurrentOwnerDemotionsAlwaysPreserveAtLeastOneOwner() throws Exception {
        String owner1 = UUID.randomUUID().toString();
        String owner2 = UUID.randomUUID().toString();
        String groupId = createTwoOwnerGroup(owner1, owner2);

        TwoWayOutcome outcome = runTwoWay(
                () -> groupService.updateMemberRole(groupId, owner2, GroupService.ROLE_MEMBER, owner1),
                () -> groupService.updateMemberRole(groupId, owner1, GroupService.ROLE_MEMBER, owner2));

        assertThat(outcome.successes()).isEqualTo(1);
        assertThat(outcome.failures()).isEqualTo(1);
        assertThat(membershipRepository.countByGroupIdAndRole(groupId, GroupService.ROLE_OWNER)).isEqualTo(1L);
    }

    @Test
    void concurrentOwnerRemovalsAlwaysPreserveAtLeastOneOwner() throws Exception {
        String owner1 = UUID.randomUUID().toString();
        String owner2 = UUID.randomUUID().toString();
        String groupId = createTwoOwnerGroup(owner1, owner2);

        TwoWayOutcome outcome = runTwoWay(
                () -> groupService.removeMember(groupId, owner2, owner1),
                () -> groupService.removeMember(groupId, owner1, owner2));

        assertThat(outcome.successes()).isEqualTo(1);
        assertThat(outcome.failures()).isEqualTo(1);
        assertThat(membershipRepository.countByGroupIdAndRole(groupId, GroupService.ROLE_OWNER)).isEqualTo(1L);
    }

    @Test
    void concurrentOwnerLeavesAlwaysPreserveAtLeastOneOwner() throws Exception {
        String owner1 = UUID.randomUUID().toString();
        String owner2 = UUID.randomUUID().toString();
        String groupId = createTwoOwnerGroup(owner1, owner2);

        TwoWayOutcome outcome = runTwoWay(
                () -> groupService.leaveGroup(groupId, owner1),
                () -> groupService.leaveGroup(groupId, owner2));

        assertThat(outcome.successes()).isEqualTo(1);
        assertThat(outcome.failures()).isEqualTo(1);
        assertThat(membershipRepository.countByGroupIdAndRole(groupId, GroupService.ROLE_OWNER)).isEqualTo(1L);
    }

    @Test
    void concurrentLeaveAndRemoveOfSameMemberProducesConsistentState() throws Exception {
        String owner = UUID.randomUUID().toString();
        String member = UUID.randomUUID().toString();
        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("LeaveRemove", "d"), owner);
        InvitationResponseDTO inv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(member), owner);
        invitationService.acceptInvitation(inv.invitationId(), member);

        TwoWayOutcome outcome = runTwoWay(
                () -> groupService.leaveGroup(group.groupId(), member),
                () -> groupService.removeMember(group.groupId(), member, owner));

        assertThat(outcome.successes()).isEqualTo(1);
        assertThat(outcome.failures()).isEqualTo(1);
        assertThat(membershipRepository.existsByGroupIdAndUserId(group.groupId(), member)).isFalse();
        assertThat(membershipRepository.countByGroupIdAndRole(group.groupId(), GroupService.ROLE_OWNER)).isEqualTo(1L);
    }

    @Test
    void failedAcceptanceAfterArchiveLeavesZeroPartialMembership() {
        String owner = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();
        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("Rollback", "d"), owner);
        InvitationResponseDTO inv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(invitee), owner);

        groupService.archiveGroup(group.groupId(), owner);

        assertThatThrownBy(() -> invitationService.acceptInvitation(inv.invitationId(), invitee))
                .isInstanceOf(InvalidInvitationStateException.class);
        assertThat(membershipRepository.existsByGroupIdAndUserId(group.groupId(), invitee)).isFalse();
        assertThat(invitationRepository.findById(inv.invitationId()).orElseThrow().getStatus())
                .isEqualTo(InvitationService.STATUS_CANCELLED);
    }
}
