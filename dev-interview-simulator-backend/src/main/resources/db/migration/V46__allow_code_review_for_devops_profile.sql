INSERT INTO profile_challenge_types (profile_id, challenge_type)
SELECT p.id, 'CODE_REVIEW'
FROM profiles p
WHERE p.code = 'DEVOPS_CLOUD'
  AND NOT EXISTS (
      SELECT 1
      FROM profile_challenge_types t
      WHERE t.profile_id = p.id
        AND t.challenge_type = 'CODE_REVIEW'
  );
