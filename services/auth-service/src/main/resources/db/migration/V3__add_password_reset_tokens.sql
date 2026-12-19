CREATE TABLE auth.password_reset_tokens (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    consumed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_auth_password_reset_tokens PRIMARY KEY (id),
    CONSTRAINT uk_auth_password_reset_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_auth_password_reset_tokens_user FOREIGN KEY (user_id)
        REFERENCES auth.users (id) ON DELETE CASCADE
);

CREATE INDEX idx_auth_password_reset_tokens_user_id
    ON auth.password_reset_tokens (user_id);

CREATE INDEX idx_auth_password_reset_tokens_expires_at
    ON auth.password_reset_tokens (expires_at);
