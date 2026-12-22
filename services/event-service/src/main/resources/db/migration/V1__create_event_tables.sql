
-- Create Event Service schema
CREATE SCHEMA IF NOT EXISTS event_service;

-- Events table
CREATE TABLE event_service.events (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    location VARCHAR(500),
    start_time TIMESTAMP WITH TIME ZONE NOT NULL,
    end_time TIMESTAMP WITH TIME ZONE,
    rsvp_deadline TIMESTAMP WITH TIME ZONE,
    max_attendees INTEGER,
    created_by_user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT chk_events_title_not_blank
        CHECK (LENGTH(TRIM(title)) > 0),

    CONSTRAINT chk_events_end_time
        CHECK (end_time IS NULL OR end_time >= start_time),

    CONSTRAINT chk_events_rsvp_deadline
        CHECK (rsvp_deadline IS NULL OR rsvp_deadline <= start_time),

    CONSTRAINT chk_events_max_attendees
        CHECK (max_attendees IS NULL OR max_attendees > 0),

    CONSTRAINT chk_events_status
        CHECK (status IN ('SCHEDULED', 'CANCELLED'))
);

-- Event RSVPs table
CREATE TABLE event_service.event_rsvps (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT fk_event_rsvps_event
        FOREIGN KEY (event_id)
        REFERENCES event_service.events (id)
        ON DELETE CASCADE,

    CONSTRAINT uq_event_rsvps_event_user
        UNIQUE (event_id, user_id),

    CONSTRAINT chk_event_rsvps_status
        CHECK (status IN ('GOING', 'MAYBE', 'NOT_GOING'))
);

-- Indexes for faster event lookups
CREATE INDEX idx_events_group_id
    ON event_service.events (group_id);

CREATE INDEX idx_events_created_by_user_id
    ON event_service.events (created_by_user_id);

CREATE INDEX idx_events_start_time
    ON event_service.events (start_time);

CREATE INDEX idx_events_status
    ON event_service.events (status);

-- Indexes for faster RSVP lookups
CREATE INDEX idx_event_rsvps_event_id
    ON event_service.event_rsvps (event_id);

CREATE INDEX idx_event_rsvps_user_id
    ON event_service.event_rsvps (user_id);

CREATE INDEX idx_event_rsvps_event_status
    ON event_service.event_rsvps (event_id, status);
