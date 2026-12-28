-- Review before applying. Soft-hides trashed chats from the UI without deleting rows.
ALTER TABLE conversations ADD COLUMN purged_at BIGINT;
