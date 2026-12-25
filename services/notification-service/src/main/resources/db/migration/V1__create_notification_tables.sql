-- CircleUp Notification Service — V1 schema migration
-- Creates notifications and notification_preferences inside the isolated 'notification_service' schema.
-- Standard SQL UNIQUE constraint on dedup_key permits multiple NULL values while enforcing
-- database-level idempotency for non-null deduplication keys in both PostgreSQL and H2.

CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    recipient_user_id UUID NOT NULL,
    actor_user_id UUID NULL,
    type VARCHAR(64) NOT NULL,
    title VARCHAR(160) NOT NULL,
    body VARCHAR(500) NOT NULL,
    reference_type VARCHAR(32) NULL,
    reference_id UUID NULL,
    group_id UUID NULL,
    dedup_key VARCHAR(180) NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at TIMESTAMP WITH TIME ZONE NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_notifications_dedup_key UNIQUE (dedup_key),
    CONSTRAINT chk_notifications_type CHECK (type IN (
        'GROUP_INVITATION',
        'GROUP_MEMBER_ADDED',
        'GROUP_MEMBER_REMOVED',
        'GROUP_ROLE_CHANGED',
        'EXPENSE_CREATED',
        'EXPENSE_UPDATED',
        'SETTLEMENT_RECORDED',
        'CALL_STARTED',
        'CALL_MISSED',
        'REPORT_SUBMITTED',
        'REPORT_DECISION'
    )),
    CONSTRAINT chk_notifications_reference_type CHECK (
        reference_type IS NULL OR reference_type IN (
            'GROUP',
            'INVITATION',
            'EXPENSE',
            'SETTLEMENT',
            'CALL',
            'REPORT'
        )
    )
);

CREATE INDEX idx_notifications_recipient_created
    ON notifications (recipient_user_id, created_at DESC);

CREATE INDEX idx_notifications_recipient_read
    ON notifications (recipient_user_id, is_read);

CREATE TABLE notification_preferences (
    user_id UUID PRIMARY KEY,
    in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    group_events_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    expense_events_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    call_events_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    report_events_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
