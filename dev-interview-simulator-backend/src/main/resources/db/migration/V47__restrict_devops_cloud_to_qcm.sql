-- DevOps & Cloud n'a pas de contenu pour les autres modes : ne garder que le QCM.
-- Idempotent, sans effet si le profil n'existe pas ; les autres profils sont inchangés.
DELETE FROM profile_challenge_types
WHERE profile_id = (SELECT id FROM profiles WHERE code = 'DEVOPS_CLOUD')
  AND challenge_type <> 'SITUATIONAL_QCM';
