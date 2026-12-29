ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS parent_profile_id BIGINT REFERENCES profiles (id),
    ADD COLUMN IF NOT EXISTS stack_name VARCHAR(40),
    ADD COLUMN IF NOT EXISTS stack_framework VARCHAR(60);

UPDATE profiles
SET stack_name = 'Java',
    stack_framework = 'Spring Boot'
WHERE code = 'DEVELOPER'
  AND stack_name IS NULL;

INSERT INTO profiles (code, name, description, active, display_order, announced, generation_guidelines,
                      parent_profile_id, stack_name, stack_framework)
SELECT v.code, v.name, v.description, TRUE, v.display_order, FALSE, v.guidelines, parent.id, v.stack_name, v.stack_framework
FROM profiles parent
CROSS JOIN (
    VALUES
        ('DEVELOPER_PHP', 'Développeur PHP', 'PHP 8, Symfony, Laravel : le back-end PHP moderne.', 10, 'PHP', 'Symfony / Laravel',
         'Profil Développeur, stack PHP 8 avec Symfony, Laravel, Doctrine et Eloquent. Mises en situation réalistes d''entretien en France. L''explication de la bonne réponse est obligatoire.'),
        ('DEVELOPER_DOTNET', 'Développeur C# / .NET', 'C#, ASP.NET Core, Entity Framework Core : le back-end .NET.', 11, 'C#', 'ASP.NET Core',
         'Profil Développeur, stack C# et .NET moderne avec ASP.NET Core et Entity Framework Core. Mises en situation réalistes d''entretien en France. L''explication de la bonne réponse est obligatoire.'),
        ('DEVELOPER_NODE', 'Développeur Node.js', 'TypeScript, Node.js, NestJS : le back-end JavaScript.', 12, 'Node.js', 'TypeScript',
         'Profil Développeur, stack Node.js et TypeScript avec Express, NestJS et Prisma. Mises en situation réalistes d''entretien en France. L''explication de la bonne réponse est obligatoire.')
) AS v(code, name, description, display_order, stack_name, stack_framework, guidelines)
WHERE parent.code = 'DEVELOPER'
  AND NOT EXISTS (SELECT 1 FROM profiles p WHERE p.code = v.code OR p.name = v.name);

INSERT INTO categories (name, description)
SELECT v.name, v.description
FROM (
    VALUES
        ('PHP 8 & POO', 'Le langage PHP moderne : typage, POO, traits, interfaces et nouveautés de PHP 8.'),
        ('Symfony', 'Le framework Symfony : conteneur de services, routing, formulaires, sécurité et événements.'),
        ('Laravel', 'Le framework Laravel : routing, middleware, files d''attente, service container et Artisan.'),
        ('Doctrine / Eloquent', 'Les ORM PHP : entités, relations, requêtes, migrations et performances.'),
        ('C# & LINQ', 'Le langage C# : types, async/await, collections, LINQ et gestion mémoire.'),
        ('ASP.NET Core', 'Le framework ASP.NET Core : middleware, injection de dépendances, API et sécurité.'),
        ('Entity Framework Core', 'L''ORM de .NET : DbContext, suivi des entités, requêtes, migrations et performances.'),
        ('JavaScript & TypeScript', 'Le langage JavaScript et le typage TypeScript : closures, promesses, types et génériques.'),
        ('Node.js', 'Le runtime Node.js : boucle d''événements, I/O non bloquantes, streams et performances.'),
        ('NestJS / Express', 'Les frameworks back-end Node.js : routing, middleware, modules, injection et guards.'),
        ('Prisma / ORM', 'L''accès aux données en Node.js : Prisma, TypeORM, migrations, transactions et N+1.')
) AS v(name, description)
WHERE NOT EXISTS (SELECT 1 FROM categories c WHERE c.name = v.name);

INSERT INTO profile_challenge_types (profile_id, challenge_type)
SELECT p.id, 'SITUATIONAL_QCM'
FROM profiles p
WHERE p.code IN ('DEVELOPER_PHP', 'DEVELOPER_DOTNET', 'DEVELOPER_NODE')
  AND NOT EXISTS (
      SELECT 1 FROM profile_challenge_types t
      WHERE t.profile_id = p.id AND t.challenge_type = 'SITUATIONAL_QCM'
  );

INSERT INTO profile_categories (profile_id, category_id)
SELECT p.id, c.id
FROM profiles p
JOIN (
    VALUES
        ('DEVELOPER_PHP', 'PHP 8 & POO'), ('DEVELOPER_PHP', 'Symfony'), ('DEVELOPER_PHP', 'Laravel'),
        ('DEVELOPER_PHP', 'Doctrine / Eloquent'),
        ('DEVELOPER_DOTNET', 'C# & LINQ'), ('DEVELOPER_DOTNET', 'ASP.NET Core'),
        ('DEVELOPER_DOTNET', 'Entity Framework Core'),
        ('DEVELOPER_NODE', 'JavaScript & TypeScript'), ('DEVELOPER_NODE', 'Node.js'),
        ('DEVELOPER_NODE', 'NestJS / Express'), ('DEVELOPER_NODE', 'Prisma / ORM')
) AS v(code, category) ON v.code = p.code
JOIN categories c ON c.name = v.category
WHERE NOT EXISTS (
    SELECT 1 FROM profile_categories pc WHERE pc.profile_id = p.id AND pc.category_id = c.id
);

INSERT INTO profile_categories (profile_id, category_id)
SELECT p.id, c.id
FROM profiles p
CROSS JOIN categories c
WHERE p.code IN ('DEVELOPER_PHP', 'DEVELOPER_DOTNET', 'DEVELOPER_NODE')
  AND c.name IN ('SQL / PostgreSQL', 'API / Backend', 'Testing', 'Git', 'Docker', 'CI / CD',
                 'Architecture', 'System Design', 'Distributed Systems')
  AND NOT EXISTS (
      SELECT 1 FROM profile_categories pc WHERE pc.profile_id = p.id AND pc.category_id = c.id
  );

INSERT INTO challenge_profiles (challenge_id, profile_id)
SELECT DISTINCT ch.id, stack.id
FROM challenges ch
JOIN challenge_profiles dev_link ON dev_link.challenge_id = ch.id
JOIN profiles dev ON dev.id = dev_link.profile_id AND dev.code = 'DEVELOPER'
JOIN challenge_categories cc ON cc.challenge_id = ch.id
JOIN categories cat ON cat.id = cc.category_id
CROSS JOIN profiles stack
WHERE stack.code IN ('DEVELOPER_PHP', 'DEVELOPER_DOTNET', 'DEVELOPER_NODE')
  AND ch.type = 'SITUATIONAL_QCM'
  AND ch.scenario_id IS NULL
  AND cat.name IN ('SQL / PostgreSQL', 'API / Backend', 'Testing', 'Git', 'Docker', 'CI / CD',
                   'Architecture', 'System Design', 'Distributed Systems')
  AND COALESCE(LOWER(ch.code_language), '') NOT IN ('java', 'kotlin', 'groovy', 'xml')
  AND NOT EXISTS (
      SELECT 1
      FROM challenge_categories other_cc
      JOIN categories other ON other.id = other_cc.category_id
      WHERE other_cc.challenge_id = ch.id
        AND other.name IN ('Java', 'Spring Boot', 'JPA / Hibernate', 'React')
  )
  AND CONCAT_WS(' ', ch.title, ch.context, ch.question, ch.code_snippet, ch.explanation)
      !~* '(java|spring|jpa|hibernate|@transactional|lombok|maven|gradle|jvm|kotlin|jdbc|junit|mockito)'
  AND NOT EXISTS (
      SELECT 1 FROM challenge_profiles existing
      WHERE existing.challenge_id = ch.id AND existing.profile_id = stack.id
  );

INSERT INTO profile_placement_positions (profile_id, display_order, difficulty, challenge_type, categories)
SELECT p.id, v.display_order, v.difficulty, 'SITUATIONAL_QCM',
       CASE WHEN v.stack THEN s.categories ELSE v.categories END
FROM profiles p
JOIN (
    VALUES
        ('DEVELOPER_PHP', 'PHP 8 & POO,Symfony,Laravel,Doctrine / Eloquent'),
        ('DEVELOPER_DOTNET', 'C# & LINQ,ASP.NET Core,Entity Framework Core'),
        ('DEVELOPER_NODE', 'JavaScript & TypeScript,Node.js,NestJS / Express,Prisma / ORM')
) AS s(code, categories) ON s.code = p.code
CROSS JOIN (
    VALUES
        (1, 'JUNIOR', TRUE, ''),
        (2, 'JUNIOR', FALSE, 'SQL / PostgreSQL,Git,Docker'),
        (3, 'INTERMEDIATE', TRUE, ''),
        (4, 'INTERMEDIATE', FALSE, 'API / Backend,Testing,CI / CD'),
        (5, 'ADVANCED', TRUE, ''),
        (6, 'ADVANCED', FALSE, 'Architecture,System Design,Distributed Systems')
) AS v(display_order, difficulty, stack, categories)
WHERE NOT EXISTS (
    SELECT 1 FROM profile_placement_positions pos
    WHERE pos.profile_id = p.id AND pos.display_order = v.display_order
);
