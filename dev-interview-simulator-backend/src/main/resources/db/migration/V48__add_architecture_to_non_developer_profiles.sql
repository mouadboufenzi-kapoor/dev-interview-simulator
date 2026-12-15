-- P4.2 — Ouvre le mode « mise en situation » (ARCHITECTURE) aux 5 profils non-DEVELOPER.
-- Données uniquement : aucun changement de schéma, aucun DELETE, aucun UPDATE.
-- Idempotent et sans effet si un profil est absent ; DEVELOPER n'est jamais cité.
INSERT INTO profile_challenge_types (profile_id, challenge_type)
SELECT p.id, 'ARCHITECTURE'
FROM profiles p
WHERE p.code IN (
        'DEVOPS_CLOUD',
        'CYBERSECURITY',
        'DATA_SCIENCE',
        'IT_PROJECT_MANAGER',
        'AI_ENGINEER'
    )
  AND NOT EXISTS (
      SELECT 1
      FROM profile_challenge_types t
      WHERE t.profile_id = p.id
        AND t.challenge_type = 'ARCHITECTURE'
  );
