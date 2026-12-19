CREATE TABLE conversations (
 id VARCHAR(36) PRIMARY KEY,
 title VARCHAR(255) NOT NULL,
 updated_at BIGINT NOT NULL,
 revision BIGINT NOT NULL
);
CREATE TABLE messages (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 conversation_id VARCHAR(36) NOT NULL,
 speaker VARCHAR(16) NOT NULL,
 content LONGTEXT NOT NULL,
 model VARCHAR(255) NOT NULL,
 FOREIGN KEY (conversation_id) REFERENCES conversations(id)
);
CREATE INDEX message_order ON messages(conversation_id, id);
