CREATE TABLE memories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    memory_key VARCHAR(128) NOT NULL,
    content VARCHAR(2000) NOT NULL,
    memory_type VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    source_conversation_id VARCHAR(36),
    importance INT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    last_accessed_at DATETIME(6),
    revision BIGINT NOT NULL,
    CONSTRAINT uq_memories_key UNIQUE (memory_key),
    CONSTRAINT fk_memory_source FOREIGN KEY (source_conversation_id) REFERENCES conversations(id),
    CONSTRAINT ck_memory_importance CHECK (importance BETWEEN 1 AND 10),
    CONSTRAINT ck_memory_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);
CREATE INDEX idx_memory_status_updated ON memories(status, updated_at, id);
