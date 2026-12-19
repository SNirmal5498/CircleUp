package com.circleup.group_service.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.circleup.group_service.entity.GroupMembership;

/** Data access for the group_memberships table. */
public interface GroupMembershipRepository extends JpaRepository<GroupMembership, String> {

    /** All members of one group, used to render group details. */
    List<GroupMembership> findByGroupId(String groupId);

    /** Lookups used for ownership checks. */
    Optional<GroupMembership> findByGroupIdAndUserId(String groupId, String userId);

    /** All memberships of one user, used to list that user's groups. */
    List<GroupMembership> findByUserId(String userId);
}
