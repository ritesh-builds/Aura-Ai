-- Review before applying. Existing conversations stay active and unpinned.
ALTER TABLE conversations ADD COLUMN pinned_at BIGINT;
ALTER TABLE conversations ADD COLUMN trashed_at BIGINT;

-- Distinguish a metadata edit from a lost acknowledgement of a chat turn.
ALTER TABLE conversations ADD COLUMN last_action_revision BIGINT;

CREATE INDEX conversations_by_status ON conversations(trashed_at, pinned_at, updated_at);
