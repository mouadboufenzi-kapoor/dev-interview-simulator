-- P3.17 — contrôles PRODUCTION, lecture seule uniquement.
-- À coller dans l'éditeur SQL Supabase. Aucune requête ne modifie quoi que ce soit.

-- 1. Historique Flyway : version, checksum, succès (comparer aux checksums locaux ci-dessous).
SELECT installed_rank, version, description, checksum, success, installed_on
FROM flyway_schema_history
ORDER BY installed_rank DESC
LIMIT 15;

-- Checksums locaux de référence :
-- V41 -2091176206 | V42 -881935100 | V43 813908160 | V44 1503328333
-- V45 1500497252 | V46 -1445284496 | V47 600156116

-- 2. Profils et types autorisés (vide = tous les types).
SELECT p.id, p.code, p.name, p.active, p.announced, p.display_order,
       COALESCE(string_agg(t.challenge_type, ',' ORDER BY t.challenge_type), '(vide)') AS allowed_types
FROM profiles p
LEFT JOIN profile_challenge_types t ON t.profile_id = p.id
GROUP BY p.id
ORDER BY p.display_order, p.code;

-- 3. Catégories et compétences.
SELECT count(*) AS categories FROM categories;
SELECT count(*) AS skills FROM skills;
SELECT id, name FROM categories ORDER BY name;
SELECT id, name FROM skills ORDER BY name;

-- 4. Questions VALIDATED actives par profil.
SELECT p.code, count(DISTINCT c.id) AS questions
FROM challenges c
JOIN challenge_profiles cp ON cp.challenge_id = c.id
JOIN profiles p ON p.id = cp.profile_id
WHERE c.active = true AND c.status = 'VALIDATED'
GROUP BY p.code
ORDER BY p.code;

-- 5. Comptes par profil, type et difficulté.
SELECT p.code, c.type, c.difficulty, count(DISTINCT c.id) AS questions
FROM challenges c
JOIN challenge_profiles cp ON cp.challenge_id = c.id
JOIN profiles p ON p.id = cp.profile_id
WHERE c.active = true AND c.status = 'VALIDATED'
GROUP BY p.code, c.type, c.difficulty
ORDER BY p.code, c.type, c.difficulty;

-- 6. Taille de la base et des tables principales.
SELECT current_database() AS database,
       pg_size_pretty(pg_database_size(current_database())) AS database_size,
       pg_size_pretty(pg_total_relation_size('challenges')) AS challenges_size,
       pg_size_pretty(pg_total_relation_size('challenge_profiles')) AS challenge_profiles_size;

-- 7. Contrôle d'intégrité : identités manquantes ou doublons de hash.
SELECT count(*) FILTER (WHERE external_id IS NULL) AS sans_external_id,
       count(*) FILTER (WHERE content_hash IS NULL) AS sans_content_hash
FROM challenges;
SELECT content_hash, count(*) AS doublons
FROM challenges
WHERE content_hash IS NOT NULL
GROUP BY content_hash
HAVING count(*) > 1;
