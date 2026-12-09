ALTER TABLE users
    ADD COLUMN IF NOT EXISTS profile_intro_seen BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE users
SET profile_intro_seen = FALSE;
