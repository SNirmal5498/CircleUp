-- V3__add_invitation_expiry.sql
-- Additive invitation expiration support.
-- Existing rows retain NULL expires_at (treated as legacy non-expiring records).

ALTER TABLE invitations
    ADD COLUMN expires_at TIMESTAMP;

CREATE INDEX idx_invitations_status_expires_at
    ON invitations (status, expires_at);
