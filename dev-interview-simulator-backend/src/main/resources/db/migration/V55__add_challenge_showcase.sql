ALTER TABLE challenges ADD COLUMN showcase BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE challenge_condense_backup (
    id BIGSERIAL PRIMARY KEY,
    challenge_id BIGINT NOT NULL UNIQUE REFERENCES challenges(id),
    context TEXT,
    question TEXT NOT NULL,
    explanation TEXT,
    options_json TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
