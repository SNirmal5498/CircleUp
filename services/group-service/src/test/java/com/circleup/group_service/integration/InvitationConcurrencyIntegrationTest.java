package com.circleup.group_service.integration;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.circleup.group_service.entity.Invitation;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.InvitationRepository;
import com.circleup.group_service.security.AccessTokenVersionStore;
import com.circleup.group_service.service.GroupService;
import com.circleup.group_service.service.InvitationService;

/**
 * Verifies invitation transition atomicity and concurrency safety using consistent
 * Group -> Invitation pessimistic write locks. Note: H2 simulates PostgreSQL FOR UPDATE
 * locking approximately; run against real PostgreSQL 17 for full MVCC verification.
 */
@SpringBootTest
@ActiveProfiles("test")
class InvitationConcurrencyIntegrationTest {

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

    private record RaceResult(int successes, int failures, Invitation finalInvitation, boolean isMember) {
    }

    private RaceResult runRace(String groupId, String invitee, String invitationId,
            Callable<InvitationResponseDTO> action1, Callable<InvitationResponseDTO> action2) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Void>> futures = List.of(action1, action2).stream()
                    .map(task -> pool.submit((Callable<Void>) () -> {
                        ready.countDown();
                        start.await();
                        try {
                            task.call();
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

        Invitation finalInv = invitationRepository.findById(invitationId).orElseThrow();
        boolean isMember = membershipRepository.existsByGroupIdAndUserId(groupId, invitee);
        return new RaceResult(ok.get(), fail.get(), finalInv, isMember);
    }

    @Test
    void acceptVsCancelProducesExactlyOneWinnerAndConsistentMembership() throws Exception {
        String owner = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();
        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("Race1", "d"), owner);
        InvitationResponseDTO inv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(invitee), owner);

        RaceResult r = runRace(group.groupId(), invitee, inv.invitationId(),
                () -> invitationService.acceptInvitation(inv.invitationId(), invitee),
                () -> invitationService.cancelInvitation(inv.invitationId(), owner));

        assertThat(r.successes()).isEqualTo(1);
        assertThat(r.failures()).isEqualTo(1);
        if ("ACCEPTED".equals(r.finalInvitation().getStatus())) {
            assertThat(r.isMember()).isTrue();
        } else {
            assertThat(r.finalInvitation().getStatus()).isEqualTo("CANCELLED");
            assertThat(r.isMember()).isFalse();
        }
    }

    @Test
    void acceptVsRejectProducesExactlyOneWinnerAndConsistentMembership() throws Exception {
        String owner = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();
        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("Race2", "d"), owner);
        InvitationResponseDTO inv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(invitee), owner);

        RaceResult r = runRace(group.groupId(), invitee, inv.invitationId(),
                () -> invitationService.acceptInvitation(inv.invitationId(), invitee),
                () -> invitationService.rejectInvitation(inv.invitationId(), invitee));

        assertThat(r.successes()).isEqualTo(1);
        assertThat(r.failures()).isEqualTo(1);
        if ("ACCEPTED".equals(r.finalInvitation().getStatus())) {
            assertThat(r.isMember()).isTrue();
        } else {
            assertThat(r.finalInvitation().getStatus()).isEqualTo("DECLINED");
            assertThat(r.isMember()).isFalse();
        }
    }

    @Test
    void concurrentAcceptsCreateExactlyOneMembership() throws Exception {
        String owner = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();
        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("Race3", "d"), owner);
        InvitationResponseDTO inv = invitationService.createInvitation(
                group.groupId(), new InvitationCreateRequestDTO(invitee), owner);

        RaceResult r = runRace(group.groupId(), invitee, inv.invitationId(),
                () -> invitationService.acceptInvitation(inv.invitationId(), invitee),
                () -> invitationService.acceptInvitation(inv.invitationId(), invitee));

        assertThat(r.successes()).isEqualTo(1);
        assertThat(r.failures()).isEqualTo(1);
        assertThat(r.finalInvitation().getStatus()).isEqualTo("ACCEPTED");
        assertThat(r.isMember()).isTrue();
        assertThat(membershipRepository.findByGroupId(group.groupId())).hasSize(2);
    }

    @Test
    void concurrentCreateInvitationsProduceExactlyOnePendingInvitation() throws Exception {
        String owner = UUID.randomUUID().toString();
        String invitee = UUID.randomUUID().toString();
        GroupResponseDTO group = groupService.createGroup(new GroupCreateRequestDTO("RaceCreate", "d"), owner);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Void>> futures = List.of(1, 2).stream()
                    .map(i -> pool.submit((Callable<Void>) () -> {
                        ready.countDown();
                        start.await();
                        try {
                            invitationService.createInvitation(
                                    group.groupId(), new InvitationCreateRequestDTO(invitee), owner);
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

        assertThat(ok.get()).isEqualTo(1);
        assertThat(fail.get()).isEqualTo(1);
        assertThat(invitationRepository.findByGroupIdAndStatus(group.groupId(), "PENDING")).hasSize(1);
    }
}
