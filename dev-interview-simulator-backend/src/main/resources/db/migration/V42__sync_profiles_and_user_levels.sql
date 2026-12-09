UPDATE simulations
SET profile_id = p.id
FROM profiles p
WHERE p.code = 'DEVELOPER'
  AND simulations.profile_id IS NULL;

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

UPDATE user_levels ul
SET level = u.level,
    updated_at = CURRENT_TIMESTAMP
FROM users u
CROSS JOIN profiles p
WHERE p.code = 'DEVELOPER'
  AND ul.user_id = u.id
  AND ul.profile_id = p.id
  AND u.level IS NOT NULL
  AND (
      ul.level IS NULL
      OR CASE u.level
             WHEN 'INTERMEDIATE' THEN 1
             WHEN 'ADVANCED' THEN 2
             ELSE 0
         END
       > CASE ul.level
             WHEN 'INTERMEDIATE' THEN 1
             WHEN 'ADVANCED' THEN 2
             ELSE 0
         END
  );
