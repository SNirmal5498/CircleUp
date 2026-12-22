package com.circleup.group_service.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.circleup.group_service.client.UserDirectoryClient;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.entity.Group;
import com.circleup.group_service.entity.GroupMembership;
import com.circleup.group_service.entity.Invitation;
import com.circleup.group_service.exception.DuplicateInvitationException;
import com.circleup.group_service.exception.GroupArchivedException;
import com.circleup.group_service.exception.GroupNotFoundException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.exception.InvalidInvitationStateException;
import com.circleup.group_service.exception.InvitationNotFoundException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.GroupRepository;
import com.circleup.group_service.repository.InvitationRepository;

/**
 * Business layer for the invitation lifecycle:
 * PENDING -> ACCEPTED (atomic MEMBER creation), DECLINED, or CANCELLED.
 * Supports configurable invitation expiration and optional User Service invitee verification.
 */
@Service
public class InvitationService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ACCEPTED = "ACCEPTED";
    public static final String STATUS_DECLINED = "DECLINED";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final Duration DEFAULT_EXPIRATION = Duration.ofDays(7);

    private final InvitationRepository invitationRepository;
    private final GroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final UserDirectoryClient userDirectoryClient;
    private final Duration invitationExpiration;
    private final boolean verifyInviteeExists;
    private final Clock clock;
    private final TransactionTemplate readTransactionTemplate;
    private final TransactionTemplate writeTransactionTemplate;

    @Autowired
    public InvitationService(
            InvitationRepository invitationRepository,
            GroupRepository groupRepository,
            GroupMembershipRepository membershipRepository,
            UserDirectoryClient userDirectoryClient,
            @Value("${circleup.invitations.expiration:7d}") Duration invitationExpiration,
            @Value("${circleup.invitations.verify-invitee-exists:false}") boolean verifyInviteeExists,
            PlatformTransactionManager transactionManager) {
        this(
                invitationRepository,
                groupRepository,
                membershipRepository,
                userDirectoryClient,
                invitationExpiration,
                verifyInviteeExists,
                Clock.systemUTC(),
                transactionManager);
    }

    public InvitationService(
            InvitationRepository invitationRepository,
            GroupRepository groupRepository,
            GroupMembershipRepository membershipRepository) {
        this(
                invitationRepository,
                groupRepository,
                membershipRepository,
                null,
                DEFAULT_EXPIRATION,
                false,
                Clock.systemUTC(),
                null);
    }

    InvitationService(
            InvitationRepository invitationRepository,
            GroupRepository groupRepository,
            GroupMembershipRepository membershipRepository,
            UserDirectoryClient userDirectoryClient,
            Duration invitationExpiration,
            boolean verifyInviteeExists,
            Clock clock) {
        this(
                invitationRepository,
                groupRepository,
                membershipRepository,
                userDirectoryClient,
                invitationExpiration,
                verifyInviteeExists,
                clock,
                null);
    }

    InvitationService(
            InvitationRepository invitationRepository,
            GroupRepository groupRepository,
            GroupMembershipRepository membershipRepository,
            UserDirectoryClient userDirectoryClient,
            Duration invitationExpiration,
            boolean verifyInviteeExists,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.invitationRepository = invitationRepository;
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
        this.userDirectoryClient = userDirectoryClient;
        if (invitationExpiration == null || invitationExpiration.isZero() || invitationExpiration.isNegative()) {
            throw new IllegalArgumentException("circleup.invitations.expiration must be a positive duration");
        }
        this.invitationExpiration = invitationExpiration;
        this.verifyInviteeExists = verifyInviteeExists;
        this.clock = clock != null ? clock : Clock.systemUTC();
        if (transactionManager != null) {
            TransactionTemplate readTx = new TransactionTemplate(transactionManager);
            readTx.setReadOnly(true);
            this.readTransactionTemplate = readTx;
            this.writeTransactionTemplate = new TransactionTemplate(transactionManager);
        } else {
            this.readTransactionTemplate = null;
            this.writeTransactionTemplate = null;
        }
    }

    /**
     * Creates an invitation without holding a pessimistic Group database lock across the
     * optional external User Service HTTP check:
     * <ol>
     *   <li>Short read-only pre-check (group exists, caller is OWNER, group ACTIVE, no duplicates).</li>
     *   <li>Optional external User Service lookup outside any DB transaction/lock.</li>
     *   <li>Short write transaction acquiring the Group pessimistic write lock and re-verifying
     *       every invariant before persisting the invitation.</li>
     * </ol>
     */
    public InvitationResponseDTO createInvitation(
            String groupId, InvitationCreateRequestDTO request, String authenticatedUserId) {
        String inviteeUserId = request.inviteeUserId().trim();

        // Phase 1: short read-only pre-check when external HTTP validation is enabled
        // (avoids calling User Service for unauthorized callers, archived groups, or obvious duplicates)
        if (verifyInviteeExists) {
            executeReadOnly(() -> {
                Group group = requireGroup(groupId);
                validateCreatePreconditions(group, inviteeUserId, authenticatedUserId);
                return null;
            });

            // Phase 2: external HTTP validation strictly outside any DB transaction or lock
            if (userDirectoryClient == null || !userDirectoryClient.userExists(inviteeUserId)) {
                throw new IllegalArgumentException("Invitee user does not exist: " + inviteeUserId);
            }
        }

        // Phase 3: short write transaction with pessimistic Group lock and full re-verification
        return executeWrite(() -> {
            Group group = groupRepository.findByIdForUpdate(groupId)
                    .orElseThrow(() -> new GroupNotFoundException(groupId));
            validateCreatePreconditions(group, inviteeUserId, authenticatedUserId);

            Instant now = Instant.now(clock);
            Invitation invitation = new Invitation();
            invitation.setInvitationId(UUID.randomUUID().toString());
            invitation.setGroupId(groupId);
            invitation.setInviteeUserId(inviteeUserId);
            invitation.setInvitedByUserId(authenticatedUserId);
            invitation.setStatus(STATUS_PENDING);
            invitation.setCreatedAt(now);
            invitation.setUpdatedAt(now);
            invitation.setExpiresAt(now.plus(invitationExpiration));
            Invitation saved = invitationRepository.save(invitation);
            return toResponse(saved, group.getName(), resolveInviterName(saved.getInvitedByUserId()));
        });
    }

    private void validateCreatePreconditions(Group group, String inviteeUserId, String authenticatedUserId) {
        String groupId = group.getGroupId();
        if (!isOwner(groupId, authenticatedUserId)) {
            throw new GroupOperationForbiddenException(
                    "Only a group owner may invite members");
        }
        if (GroupService.STATUS_ARCHIVED.equals(group.getStatus())) {
            throw new GroupArchivedException(groupId);
        }
        membershipRepository.findByGroupIdAndUserId(groupId, inviteeUserId)
                .ifPresent(existing -> {
                    throw new DuplicateInvitationException("User is already a member of this group");
                });
        invitationRepository.findByGroupIdAndInviteeUserIdAndStatus(groupId, inviteeUserId, STATUS_PENDING)
                .ifPresent(existing -> {
                    throw new DuplicateInvitationException(
                            "A pending invitation already exists for this user and group");
                });
    }

    private Group requireGroup(String groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new GroupNotFoundException(groupId));
    }

    private <T> T executeReadOnly(Supplier<T> action) {
        if (readTransactionTemplate == null) {
            return action.get();
        }
        return readTransactionTemplate.execute(status -> action.get());
    }

    private <T> T executeWrite(Supplier<T> action) {
        if (writeTransactionTemplate == null) {
            return action.get();
        }
        return writeTransactionTemplate.execute(status -> action.get());
    }

    @Transactional(readOnly = true)
    public InvitationResponseDTO getInvitationById(String invitationId, String authenticatedUserId) {
        Invitation invitation = requireInvitation(invitationId);
        boolean allowed = invitation.getInviteeUserId().equals(authenticatedUserId)
                || isOwner(invitation.getGroupId(), authenticatedUserId);
        if (!allowed) {
            throw new GroupOperationForbiddenException(
                    "Only the invited user or a group owner may view this invitation");
        }
        return toResponse(
                invitation,
                resolveGroupName(invitation.getGroupId()),
                resolveInviterName(invitation.getInvitedByUserId()));
    }

    @Transactional(readOnly = true)
    public List<InvitationResponseDTO> listInvitationsForUser(String authenticatedUserId, String statusFilter) {
        List<Invitation> invitations;
        if (statusFilter != null && !statusFilter.isBlank()) {
            String normalized = statusFilter.trim().toUpperCase();
            invitations = invitationRepository
                    .findByInviteeUserIdAndStatusOrderByCreatedAtDesc(authenticatedUserId, normalized);
        } else {
            invitations = invitationRepository.findByInviteeUserIdOrderByCreatedAtDesc(authenticatedUserId);
        }
        if (invitations.isEmpty()) {
            return List.of();
        }
        Set<String> groupIds = invitations.stream()
                .map(Invitation::getGroupId)
                .collect(Collectors.toSet());
        Map<String, String> groupNamesById = groupRepository.findAllById(groupIds).stream()
                .filter(g -> g.getName() != null)
                .collect(Collectors.toMap(Group::getGroupId, Group::getName, (existing, replacement) -> existing));
        Set<String> inviterIds = invitations.stream()
                .map(Invitation::getInvitedByUserId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());
        Map<String, String> inviterNamesById = resolveInviterNames(inviterIds);
        return invitations.stream()
                .map(invitation -> toResponse(
                        invitation,
                        groupNamesById.get(invitation.getGroupId()),
                        inviterNamesById.get(invitation.getInvitedByUserId())))
                .toList();
    }

    @Transactional
    public InvitationResponseDTO acceptInvitation(String invitationId, String authenticatedUserId) {
        LockedContext ctx = lockGroupThenInvitation(invitationId);
        Invitation invitation = ctx.invitation();
        Group group = ctx.group();

        requireInviteeAndPending(invitation, authenticatedUserId);
        Instant now = Instant.now(clock);
        if (invitation.getExpiresAt() != null && !invitation.getExpiresAt().isAfter(now)) {
            throw new InvalidInvitationStateException("Invitation has expired");
        }
        if (GroupService.STATUS_ARCHIVED.equals(group.getStatus())) {
            throw new GroupArchivedException(group.getGroupId());
        }

        if (membershipRepository.existsByGroupIdAndUserId(invitation.getGroupId(), authenticatedUserId)) {
            throw new DuplicateInvitationException("User is already a member of this group");
        }

        GroupMembership membership = new GroupMembership();
        membership.setMembershipId(UUID.randomUUID().toString());
        membership.setGroupId(invitation.getGroupId());
        membership.setUserId(authenticatedUserId);
        membership.setRole(GroupService.ROLE_MEMBER);
        membership.setCreatedAt(now);
        membershipRepository.save(membership);

        invitation.setStatus(STATUS_ACCEPTED);
        invitation.setUpdatedAt(now);
        Invitation saved = invitationRepository.save(invitation);
        return toResponse(saved, group.getName(), resolveInviterName(saved.getInvitedByUserId()));
    }

    @Transactional
    public InvitationResponseDTO rejectInvitation(String invitationId, String authenticatedUserId) {
        LockedContext ctx = lockGroupThenInvitation(invitationId);
        Invitation invitation = ctx.invitation();
        requireInviteeAndPending(invitation, authenticatedUserId);

        invitation.setStatus(STATUS_DECLINED);
        invitation.setUpdatedAt(Instant.now(clock));
        Invitation saved = invitationRepository.save(invitation);
        return toResponse(saved, ctx.group().getName(), resolveInviterName(saved.getInvitedByUserId()));
    }

    @Transactional
    public InvitationResponseDTO cancelInvitation(String invitationId, String authenticatedUserId) {
        LockedContext ctx = lockGroupThenInvitation(invitationId);
        Invitation invitation = ctx.invitation();
        if (!isOwner(invitation.getGroupId(), authenticatedUserId)) {
            throw new GroupOperationForbiddenException(
                    "Only a group owner may cancel invitations");
        }
        if (!STATUS_PENDING.equals(invitation.getStatus())) {
            throw new InvalidInvitationStateException("Only pending invitations can be cancelled");
        }

        invitation.setStatus(STATUS_CANCELLED);
        invitation.setUpdatedAt(Instant.now(clock));
        Invitation saved = invitationRepository.save(invitation);
        return toResponse(saved, ctx.group().getName(), resolveInviterName(saved.getInvitedByUserId()));
    }

    /**
     * Consistent lock ordering: Group row first, Invitation row second (matches archiveGroup).
     * Uses a scalar query for groupId so the Invitation entity is NOT cached in Hibernate's
     * L1 persistence context before the lock is acquired, guaranteeing fresh DB state.
     */
    private LockedContext lockGroupThenInvitation(String invitationId) {
        String groupId = invitationRepository.findGroupIdById(invitationId)
                .orElseThrow(() -> new InvitationNotFoundException(invitationId));

        Group group = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new GroupNotFoundException(groupId));
        Invitation lockedInvitation = invitationRepository.findByIdForUpdate(invitationId)
                .orElseThrow(() -> new InvitationNotFoundException(invitationId));

        if (!groupId.equals(lockedInvitation.getGroupId())) {
            throw new InvalidInvitationStateException("Invitation group association changed concurrently");
        }
        return new LockedContext(group, lockedInvitation);
    }

    private record LockedContext(Group group, Invitation invitation) {
    }

    private void requireInviteeAndPending(Invitation invitation, String authenticatedUserId) {
        if (!invitation.getInviteeUserId().equals(authenticatedUserId)) {
            throw new GroupOperationForbiddenException(
                    "Only the invited user can respond to this invitation");
        }
        if (!STATUS_PENDING.equals(invitation.getStatus())) {
            throw new InvalidInvitationStateException("Invitation has already been answered or cancelled");
        }
    }

    private boolean isOwner(String groupId, String userId) {
        return membershipRepository.findByGroupIdAndUserId(groupId, userId)
                .map(m -> GroupService.ROLE_OWNER.equals(m.getRole()))
                .orElse(false);
    }

    private Invitation requireInvitation(String invitationId) {
        return invitationRepository.findById(invitationId)
                .orElseThrow(() -> new InvitationNotFoundException(invitationId));
    }

    private String resolveGroupName(String groupId) {
        return groupRepository.findById(groupId)
                .map(Group::getName)
                .orElse(null);
    }

    private String resolveInviterName(String inviterUserId) {
        if (inviterUserId == null || inviterUserId.isBlank()) {
            return null;
        }
        return resolveInviterNames(Set.of(inviterUserId)).get(inviterUserId);
    }

    private Map<String, String> resolveInviterNames(Collection<String> inviterUserIds) {
        if (userDirectoryClient == null || inviterUserIds == null || inviterUserIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> names = userDirectoryClient.findDisplayNamesByUserIds(inviterUserIds);
        return names != null ? names : Map.of();
    }

    private InvitationResponseDTO toResponse(Invitation invitation, String groupName, String inviterName) {
        return new InvitationResponseDTO(
                invitation.getInvitationId(),
                invitation.getGroupId(),
                invitation.getInviteeUserId(),
                invitation.getInvitedByUserId(),
                invitation.getStatus(),
                invitation.getCreatedAt(),
                invitation.getUpdatedAt(),
                invitation.getExpiresAt(),
                groupName,
                inviterName);
    }
}
