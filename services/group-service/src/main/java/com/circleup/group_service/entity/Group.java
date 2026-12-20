package com.circleup.group_service.entity;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Database-mapped representation of one group row.
 *
 * createdByUserId stores a plain user identifier owned by User Service;
 * it is deliberately NOT a cross-schema foreign key.
 */
@Entity
@Table(name = "groups", schema = "group_service")
public class Group {

    @Id
    private String groupId;

    private String name;
    private String description;
    private String createdByUserId;
    private Instant createdAt;

    public Group() {
        // Required by JPA; also used when creating new groups.
    }

    public String getGroupId() { return groupId; }

    public void setGroupId(String groupId) { this.groupId = groupId; }

    public String getName() { return name; }

    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }

    public void setDescription(String description) { this.description = description; }

    public String getCreatedByUserId() { return createdByUserId; }

    public void setCreatedByUserId(String createdByUserId) {
        this.createdByUserId = createdByUserId;
    }

    public Instant getCreatedAt() { return createdAt; }

    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
