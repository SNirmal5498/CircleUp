package com.circleup.group_service.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.circleup.group_service.entity.Invitation;

/** Data access for the invitations table. */
public interface InvitationRepository extends JpaRepository<Invitation, String> {

    /** Guards against issuing two pending invitations to the same invitee. */
    Optional<Invitation> findByGroupIdAndInviteeUserIdAndStatus(
            String groupId, String inviteeUserId, String status);
}
