package com.circleup.group_service.entity;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Membership of one user in one group, with the group-level role
 * ("OWNER" or "MEMBER").
 */
@Entity
@Table(name = "group_memberships", schema = "group_service")
public class GroupMembership {

    @Id
    private String membershipId;

    private String groupId;
    private String userId;
    private String role;
    private Instant createdAt;

    public GroupMembership() {
        // Required by JPA.
    }

    public String getMembershipId() { return membershipId; }

    public void setMembershipId(String membershipId) { this.membershipId = membershipId; }

    public String getGroupId() { return groupId; }

    public void setGroupId(String groupId) { this.groupId = groupId; }

    public String getUserId() { return userId; }

    public void setUserId(String userId) { this.userId = userId; }

    public String getRole() { return role; }

    public void setRole(String role) { this.role = role; }

    public Instant getCreatedAt() { return createdAt; }

    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
