-- Forward-only migration removing the unused 'NOTE' moderation action type (audit finding RS-04).
-- Does not modify the already-authored V1 migration.

ALTER TABLE moderation_actions
    DROP CONSTRAINT chk_moderation_actions_type;

ALTER TABLE moderation_actions
    ADD CONSTRAINT chk_moderation_actions_type
    CHECK (action_type IN ('START_REVIEW', 'RESOLVE', 'REJECT'));
