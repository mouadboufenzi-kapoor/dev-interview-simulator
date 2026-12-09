ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS generation_guidelines TEXT;

INSERT INTO profiles (code, name, description, active, display_order, announced, generation_guidelines)
SELECT 'DEVOPS_CLOUD',
       'DevOps & Cloud',
       'Conteneurs, CI/CD, cloud et fiabilité : teste tes réflexes d''ingénieur DevOps.',
       TRUE,
       1,
       TRUE,
       'Niveau Junior : commandes et concepts de base. Niveau Confirmé : diagnostic et conception. Niveau Senior : architecture, fiabilité, coûts et compromis. Mises en situation réalistes. Un extrait de log de 10 lignes maximum peut figurer dans l''énoncé si utile. Aucune question sur des versions ou des détails propres à un fournisseur. L''explication de la bonne réponse est obligatoire. Contexte : entretien technique en France.'
WHERE NOT EXISTS (
    SELECT 1
    FROM profiles
    WHERE code = 'DEVOPS_CLOUD'
       OR name = 'DevOps & Cloud'
);

INSERT INTO categories (name, description)
SELECT v.name, v.description
FROM (
    VALUES
        ('Linux & réseau', 'Systèmes Linux, processus, droits, réseau et diagnostic d''incidents.'),
        ('Kubernetes', 'Orchestration de conteneurs : déploiements, services et montée en charge.'),
        ('Infra as Code', 'Terraform, Ansible : décrire et versionner l''infrastructure.'),
        ('Cloud', 'Services cloud, coûts, disponibilité et architecture des environnements.'),
        ('Observabilité', 'Métriques, logs et alertes pour comprendre l''état d''un système.'),
        ('Fiabilité', 'Disponibilité, reprise après incident et gestion des risques.')
) AS v(name, description)
WHERE NOT EXISTS (
    SELECT 1
    FROM categories c
    WHERE c.name = v.name
);

INSERT INTO profile_challenge_types (profile_id, challenge_type)
SELECT p.id, v.challenge_type
FROM profiles p
CROSS JOIN (
    VALUES
        ('SITUATIONAL_QCM'),
        ('PROBLEM_SOLVING'),
        ('ARCHITECTURE'),
        ('SEQUENTIAL_REASONING')
) AS v(challenge_type)
WHERE p.code = 'DEVOPS_CLOUD'
  AND NOT EXISTS (
      SELECT 1
      FROM profile_challenge_types t
      WHERE t.profile_id = p.id
        AND t.challenge_type = v.challenge_type
  );

INSERT INTO profile_placement_positions (profile_id, display_order, difficulty, challenge_type, categories)
SELECT p.id, v.display_order, v.difficulty, v.challenge_type, v.categories
FROM profiles p
CROSS JOIN (
    VALUES
        (1, 'JUNIOR', 'SITUATIONAL_QCM', 'Docker'),
        (2, 'JUNIOR', 'SITUATIONAL_QCM', 'Linux & réseau'),
        (3, 'INTERMEDIATE', 'SITUATIONAL_QCM', 'CI / CD'),
        (4, 'INTERMEDIATE', 'SITUATIONAL_QCM', 'Kubernetes'),
        (5, 'INTERMEDIATE', 'SITUATIONAL_QCM', 'Cloud'),
        (6, 'ADVANCED', 'SITUATIONAL_QCM', 'Cloud')
) AS v(display_order, difficulty, challenge_type, categories)
WHERE p.code = 'DEVOPS_CLOUD'
  AND NOT EXISTS (
      SELECT 1
      FROM profile_placement_positions pos
      WHERE pos.profile_id = p.id
        AND pos.display_order = v.display_order
  );
