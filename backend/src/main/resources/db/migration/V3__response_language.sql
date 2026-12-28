-- Review before applying. A conversation inherits the personal default until overridden.
ALTER TABLE conversations ADD COLUMN response_language VARCHAR(16) NOT NULL DEFAULT 'DEFAULT';

CREATE TABLE user_preferences (
    preference_key VARCHAR(80) PRIMARY KEY,
    preference_value VARCHAR(80) NOT NULL,
    updated_at BIGINT NOT NULL,
    revision BIGINT NOT NULL
);

INSERT INTO user_preferences (preference_key, preference_value, updated_at, revision)
VALUES ('response.language', 'AUTO', 0, 0);
