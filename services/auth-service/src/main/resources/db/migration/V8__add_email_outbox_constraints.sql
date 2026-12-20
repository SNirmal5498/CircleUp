ALTER TABLE auth.email_outbox
    ADD CONSTRAINT chk_auth_email_outbox_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'DEAD_LETTER'));

ALTER TABLE auth.email_outbox
    ADD CONSTRAINT chk_auth_email_outbox_email_type
        CHECK (email_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET'));

ALTER TABLE auth.email_outbox
    ADD CONSTRAINT chk_auth_email_outbox_attempt_count_non_negative
        CHECK (attempt_count >= 0);

ALTER TABLE auth.email_outbox
    ADD CONSTRAINT chk_auth_email_outbox_max_attempts_positive
        CHECK (max_attempts >= 1);
