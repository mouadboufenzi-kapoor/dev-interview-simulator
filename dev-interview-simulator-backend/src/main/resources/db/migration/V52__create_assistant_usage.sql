CREATE TABLE assistant_usage (
    id BIGSERIAL PRIMARY KEY,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    new_conversation BOOLEAN NOT NULL DEFAULT FALSE,
    authenticated BOOLEAN NOT NULL DEFAULT FALSE,
    outcome VARCHAR(32) NOT NULL,
    chat_step VARCHAR(80),
    fallback_count INTEGER NOT NULL DEFAULT 0,
    latency_ms INTEGER NOT NULL DEFAULT 0,
    message_length INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX idx_assistant_usage_created_at
    ON assistant_usage (created_at);
