package com.circleup.event.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "events", schema = "event_service")
public class Event {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "description")
    private String description;

    @Column(name = "location", length = 500)
    private String location;

    @Column(name = "start_time", nullable = false)
    private OffsetDateTime startTime;

    @Column(name = "end_time")
    private OffsetDateTime endTime;

    @Column(name = "rsvp_deadline")
    private OffsetDateTime rsvpDeadline;

    @Column(name = "max_attendees")
    private Integer maxAttendees;

    @Column(name = "created_by_user_id", nullable = false)
    private UUID createdByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private EventStatus status = EventStatus.SCHEDULED;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Event() {
    }

    public Event(
            UUID id,
            UUID groupId,
            String title,
            String description,
            String location,
            OffsetDateTime startTime,
            OffsetDateTime endTime,
            OffsetDateTime rsvpDeadline,
            Integer maxAttendees,
            UUID createdByUserId,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
        this.id = id;
        this.groupId = groupId;
        this.title = title;
        this.description = description;
        this.location = location;
        this.startTime = startTime;
        this.endTime = endTime;
        this.rsvpDeadline = rsvpDeadline;
        this.maxAttendees = maxAttendees;
        this.createdByUserId = createdByUserId;
        this.status = EventStatus.SCHEDULED;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getGroupId() {
        return groupId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getLocation() {
        return location;
    }

    public OffsetDateTime getStartTime() {
        return startTime;
    }

    public OffsetDateTime getEndTime() {
        return endTime;
    }

    public OffsetDateTime getRsvpDeadline() {
        return rsvpDeadline;
    }

    public Integer getMaxAttendees() {
        return maxAttendees;
    }

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }

    public EventStatus getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void updateDetails(
            String title,
            String description,
            String location,
            OffsetDateTime startTime,
            OffsetDateTime endTime,
            OffsetDateTime rsvpDeadline,
            Integer maxAttendees
    ) {
        this.title = title;
        this.description = description;
        this.location = location;
        this.startTime = startTime;
        this.endTime = endTime;
        this.rsvpDeadline = rsvpDeadline;
        this.maxAttendees = maxAttendees;
    }

    public void cancel() {
        this.status = EventStatus.CANCELLED;
    }

    public void updateUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
