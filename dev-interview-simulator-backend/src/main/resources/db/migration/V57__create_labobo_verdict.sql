CREATE TABLE labobo_verdict (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    signature VARCHAR(100) NOT NULL,
    stamp VARCHAR(20) NOT NULL,
    sentence TEXT NOT NULL,
    provider VARCHAR(60),
    generation_day DATE,
    generation_count INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);
