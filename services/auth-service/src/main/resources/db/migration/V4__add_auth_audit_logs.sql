CREATE TABLE auth.audit_logs (
    id UUID NOT NULL,
    user_id UUID,
    event_type VARCHAR(64) NOT NULL,
    outcome VARCHAR(16) NOT NULL,
    event_timestamp TIMESTAMP WITH TIME ZONE NOT NULL,
    correlation_id VARCHAR(128),
    source_ip VARCHAR(64),
    user_agent VARCHAR(255),
    metadata VARCHAR(1024),
    CONSTRAINT pk_auth_audit_logs PRIMARY KEY (id)
);

CREATE INDEX idx_auth_audit_logs_user_id
    ON auth.audit_logs (user_id);

CREATE INDEX idx_auth_audit_logs_event_type
    ON auth.audit_logs (event_type);

CREATE INDEX idx_auth_audit_logs_timestamp
    ON auth.audit_logs (event_timestamp);
