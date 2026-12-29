INSERT INTO profile_challenge_types (profile_id, challenge_type)
SELECT p.id, v.challenge_type
FROM profiles p
CROSS JOIN (VALUES ('CODE_REVIEW'), ('ARCHITECTURE')) AS v(challenge_type)
WHERE p.code IN ('DEVELOPER_PHP', 'DEVELOPER_DOTNET', 'DEVELOPER_NODE')
  AND NOT EXISTS (
      SELECT 1 FROM profile_challenge_types t
      WHERE t.profile_id = p.id AND t.challenge_type = v.challenge_type
  );
