-- CircleUp Call Service — V1 schema migration
-- Creates call_sessions and call_participants inside the isolated 'call_service' schema.
-- active_group_id enforces at most one ACTIVE call per group in both PostgreSQL and H2:
--   ACTIVE -> active_group_id = group_id
--   ENDED  -> active_group_id = NULL (standard SQL UNIQUE permits multiple NULLs)

CREATE TABLE call_sessions (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL,
    active_group_id UUID NULL,
    created_by_user_id UUID NOT NULL,
    room_name VARCHAR(128) NOT NULL,
    call_type VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ended_at TIMESTAMP WITH TIME ZONE NULL,
    ended_by_user_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_call_sessions_room_name UNIQUE (room_name),
    CONSTRAINT uk_call_sessions_active_group UNIQUE (active_group_id),
    CONSTRAINT chk_call_sessions_type CHECK (call_type IN ('AUDIO', 'VIDEO')),
    CONSTRAINT chk_call_sessions_status CHECK (status IN ('ACTIVE', 'ENDED')),
    CONSTRAINT chk_call_sessions_active_group CHECK (
        (status = 'ACTIVE' AND active_group_id = group_id)
        OR (status = 'ENDED' AND active_group_id IS NULL)
    )
);

CREATE INDEX idx_call_sessions_group_status ON call_sessions (group_id, status);
CREATE INDEX idx_call_sessions_group_created ON call_sessions (group_id, created_at DESC);

CREATE TABLE call_participants (
    id UUID PRIMARY KEY,
    call_id UUID NOT NULL,
    user_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL,
    joined_at TIMESTAMP WITH TIME ZONE NOT NULL,
    left_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_call_participants_call FOREIGN KEY (call_id) REFERENCES call_sessions (id) ON DELETE CASCADE,
    CONSTRAINT uk_call_participants_call_user UNIQUE (call_id, user_id),
    CONSTRAINT chk_call_participants_status CHECK (status IN ('JOINED', 'LEFT'))
);

CREATE INDEX idx_call_participants_call_status ON call_participants (call_id, status);
CREATE INDEX idx_call_participants_user_id ON call_participants (user_id);
