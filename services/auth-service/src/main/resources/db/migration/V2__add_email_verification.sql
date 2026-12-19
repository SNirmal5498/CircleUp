ALTER TABLE auth.users
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE auth.email_verification_tokens (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    consumed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_auth_email_verification_tokens PRIMARY KEY (id),
    CONSTRAINT uk_auth_email_verification_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_auth_email_verification_tokens_user FOREIGN KEY (user_id)
        REFERENCES auth.users (id) ON DELETE CASCADE
);

CREATE INDEX idx_auth_email_verification_tokens_user_id
    ON auth.email_verification_tokens (user_id);

CREATE INDEX idx_auth_email_verification_tokens_expires_at
    ON auth.email_verification_tokens (expires_at);
