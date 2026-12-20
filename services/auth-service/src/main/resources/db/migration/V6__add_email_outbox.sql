CREATE TABLE auth.email_outbox (
    id UUID NOT NULL,
    email_type VARCHAR(64) NOT NULL,
    recipient_email VARCHAR(255) NOT NULL,
    encrypted_payload TEXT,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    status VARCHAR(32) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    locked_until TIMESTAMP WITH TIME ZONE,
    last_error_code VARCHAR(128),
    sent_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_auth_email_outbox PRIMARY KEY (id)
);

CREATE INDEX idx_auth_email_outbox_status_next_attempt
    ON auth.email_outbox (status, next_attempt_at);

CREATE INDEX idx_auth_email_outbox_status_locked_until
    ON auth.email_outbox (status, locked_until);

CREATE INDEX idx_auth_email_outbox_created_at
    ON auth.email_outbox (created_at);
