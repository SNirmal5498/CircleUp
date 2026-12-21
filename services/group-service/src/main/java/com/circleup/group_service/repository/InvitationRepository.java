package com.circleup.group_service.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.circleup.group_service.entity.Invitation;

import jakarta.persistence.LockModeType;

/** Data access for the invitations table. */
public interface InvitationRepository extends JpaRepository<Invitation, String> {

    /**
     * Scalar lookup that avoids loading the Invitation entity into the Hibernate L1 cache
     * before acquiring locks in Group -> Invitation order.
     */
    @Query("SELECT i.groupId FROM Invitation i WHERE i.invitationId = :invitationId")
    Optional<String> findGroupIdById(@Param("invitationId") String invitationId);

    /**
     * Pessimistic write lock for serializing invitation lifecycle transitions.
     * Callers must always lock the parent Group row BEFORE calling this method
     * to maintain a consistent lock order and prevent deadlocks.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Invitation i WHERE i.invitationId = :invitationId")
    Optional<Invitation> findByIdForUpdate(@Param("invitationId") String invitationId);

    Optional<Invitation> findByGroupIdAndInviteeUserIdAndStatus(
            String groupId, String inviteeUserId, String status);

    List<Invitation> findByInviteeUserIdOrderByCreatedAtDesc(String inviteeUserId);

    List<Invitation> findByInviteeUserIdAndStatusOrderByCreatedAtDesc(String inviteeUserId, String status);

    List<Invitation> findByGroupIdAndStatus(String groupId, String status);
}
