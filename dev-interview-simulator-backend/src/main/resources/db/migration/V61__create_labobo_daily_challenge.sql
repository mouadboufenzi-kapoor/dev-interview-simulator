CREATE TABLE labobo_daily_challenge (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    profile_id BIGINT NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
    challenge_id BIGINT NOT NULL REFERENCES challenges(id) ON DELETE CASCADE,
    challenge_day DATE NOT NULL,
    reason VARCHAR(20) NOT NULL,
    category_id BIGINT REFERENCES categories(id) ON DELETE SET NULL,
    selected_option_id BIGINT,
    correct BOOLEAN,
    answered_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_labobo_daily_challenge_day UNIQUE (user_id, profile_id, challenge_day)
);

CREATE INDEX idx_labobo_daily_challenge_user_day ON labobo_daily_challenge (user_id, challenge_day);
CREATE INDEX idx_labobo_daily_challenge_challenge ON labobo_daily_challenge (user_id, challenge_id);
