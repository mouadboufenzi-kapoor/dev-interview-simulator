CREATE TABLE challenge_quality (
    challenge_id BIGINT PRIMARY KEY REFERENCES challenges(id) ON DELETE CASCADE,
    ease_score INTEGER NOT NULL,
    reasons TEXT NOT NULL,
    answers_count INTEGER NOT NULL DEFAULT 0,
    success_rate NUMERIC(5, 2),
    suspicious BOOLEAN NOT NULL DEFAULT FALSE,
    scanned_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_challenge_quality_score ON challenge_quality (ease_score DESC);
