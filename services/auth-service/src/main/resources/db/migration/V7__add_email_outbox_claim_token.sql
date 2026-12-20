ALTER TABLE auth.email_outbox
    ADD COLUMN claim_token VARCHAR(64);
