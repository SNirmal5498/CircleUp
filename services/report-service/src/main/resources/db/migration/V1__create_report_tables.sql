-- CircleUp Report Service — V1 schema migration
-- Creates reports and moderation_actions strictly inside the isolated 'report_service' schema.
-- active_dedup_key enforces at most one open (PENDING or UNDER_REVIEW) report per
-- (reporter_user_id, target_type, target_id) in both PostgreSQL and H2:
--   PENDING / UNDER_REVIEW -> "<reporterUserId>:<targetType>:<targetId>"
--   RESOLVED / REJECTED    -> NULL (standard SQL UNIQUE permits multiple NULLs)

CREATE TABLE reports (
    id UUID PRIMARY KEY,
    reporter_user_id UUID NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_id UUID NOT NULL,
    active_dedup_key VARCHAR(128) NULL,
    reason VARCHAR(32) NOT NULL,
    description VARCHAR(1000) NULL,
    status VARCHAR(16) NOT NULL,
    assigned_admin_id UUID NULL,
    resolution_note VARCHAR(1000) NULL,
    resolved_at TIMESTAMP WITH TIME ZONE NULL,
    resolved_by_user_id UUID NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_reports_active_dedup_key UNIQUE (active_dedup_key),
    CONSTRAINT chk_reports_target_type CHECK (target_type IN ('USER', 'GROUP')),
    CONSTRAINT chk_reports_reason CHECK (reason IN (
        'SPAM',
        'HARASSMENT',
        'INAPPROPRIATE_CONTENT',
        'SCAM_FRAUD',
        'IMPERSONATION',
        'OTHER'
    )),
    CONSTRAINT chk_reports_status CHECK (status IN ('PENDING', 'UNDER_REVIEW', 'RESOLVED', 'REJECTED')),
    CONSTRAINT chk_reports_active_dedup CHECK (
        (status IN ('PENDING', 'UNDER_REVIEW') AND active_dedup_key IS NOT NULL)
        OR (status IN ('RESOLVED', 'REJECTED') AND active_dedup_key IS NULL)
    )
);

CREATE INDEX idx_reports_status_created ON reports (status, created_at DESC);
CREATE INDEX idx_reports_reporter_created ON reports (reporter_user_id, created_at DESC);
CREATE INDEX idx_reports_target ON reports (target_type, target_id);

CREATE TABLE moderation_actions (
    id UUID PRIMARY KEY,
    report_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    action_type VARCHAR(24) NOT NULL,
    from_status VARCHAR(16) NULL,
    to_status VARCHAR(16) NOT NULL,
    note VARCHAR(1000) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_moderation_actions_report FOREIGN KEY (report_id) REFERENCES reports (id) ON DELETE CASCADE,
    CONSTRAINT chk_moderation_actions_type CHECK (action_type IN ('START_REVIEW', 'RESOLVE', 'REJECT', 'NOTE')),
    CONSTRAINT chk_moderation_actions_to_status CHECK (to_status IN ('PENDING', 'UNDER_REVIEW', 'RESOLVED', 'REJECTED')),
    CONSTRAINT chk_moderation_actions_from_status CHECK (
        from_status IS NULL OR from_status IN ('PENDING', 'UNDER_REVIEW', 'RESOLVED', 'REJECTED')
    )
);

CREATE INDEX idx_moderation_actions_report_created ON moderation_actions (report_id, created_at ASC);
