ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS display_order INTEGER NOT NULL DEFAULT 0;

ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS announced BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS user_levels (
    user_id BIGINT NOT NULL,
    profile_id BIGINT NOT NULL,
    level VARCHAR(20),
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, profile_id),
    CONSTRAINT fk_user_levels_user
        FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_user_levels_profile
        FOREIGN KEY (profile_id) REFERENCES profiles(id)
);

INSERT INTO user_levels (user_id, profile_id, level, updated_at)
SELECT u.id, p.id, u.level, CURRENT_TIMESTAMP
FROM users u
CROSS JOIN profiles p
WHERE p.code = 'DEVELOPER'
  AND u.level IS NOT NULL
  AND NOT EXISTS (
      SELECT 1
      FROM user_levels ul
      WHERE ul.user_id = u.id
        AND ul.profile_id = p.id
  );

CREATE TABLE IF NOT EXISTS profile_placement_positions (
    profile_id BIGINT NOT NULL,
    display_order INTEGER NOT NULL,
    difficulty VARCHAR(20) NOT NULL,
    challenge_type VARCHAR(30) NOT NULL,
    categories VARCHAR(120) NOT NULL,
    PRIMARY KEY (profile_id, display_order),
    CONSTRAINT fk_profile_placement_positions_profile
        FOREIGN KEY (profile_id) REFERENCES profiles(id)
);

INSERT INTO profile_placement_positions (profile_id, display_order, difficulty, challenge_type, categories)
SELECT p.id, v.display_order, v.difficulty, v.challenge_type, v.categories
FROM profiles p
CROSS JOIN (
    VALUES
        (1, 'JUNIOR', 'SITUATIONAL_QCM', 'Java'),
        (2, 'JUNIOR', 'SITUATIONAL_QCM', 'Spring Boot'),
        (3, 'INTERMEDIATE', 'SITUATIONAL_QCM', 'Java'),
        (4, 'INTERMEDIATE', 'CODE_REVIEW', 'Spring Boot'),
        (5, 'INTERMEDIATE', 'SITUATIONAL_QCM', 'Java,Spring Boot'),
        (6, 'ADVANCED', 'SITUATIONAL_QCM', 'Java,Spring Boot')
) AS v(display_order, difficulty, challenge_type, categories)
WHERE p.code = 'DEVELOPER'
  AND NOT EXISTS (
      SELECT 1
      FROM profile_placement_positions pos
      WHERE pos.profile_id = p.id
        AND pos.display_order = v.display_order
  );

UPDATE simulations
SET profile_id = p.id
FROM profiles p
WHERE p.code = 'DEVELOPER'
  AND simulations.profile_id IS NULL;
