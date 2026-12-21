-- V2__add_group_lifecycle_and_constraints.sql
-- Additive lifecycle fields, constraints, and indexes for Group Service.

ALTER TABLE groups
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';

ALTER TABLE groups
    ADD COLUMN archived_at TIMESTAMP;

ALTER TABLE groups
    ADD COLUMN updated_at TIMESTAMP;

ALTER TABLE groups
    ADD CONSTRAINT chk_groups_status
        CHECK (status IN ('ACTIVE', 'ARCHIVED'));

ALTER TABLE invitations
    ADD COLUMN updated_at TIMESTAMP;

ALTER TABLE invitations
    ADD CONSTRAINT chk_invitations_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED'));

ALTER TABLE group_memberships
    ADD CONSTRAINT chk_group_memberships_role
        CHECK (role IN ('OWNER', 'MEMBER'));

CREATE INDEX idx_group_memberships_group_id ON group_memberships (group_id);
CREATE INDEX idx_group_memberships_user_id ON group_memberships (user_id);
CREATE INDEX idx_invitations_group_id ON invitations (group_id);
CREATE INDEX idx_invitations_invitee_user_id ON invitations (invitee_user_id);
