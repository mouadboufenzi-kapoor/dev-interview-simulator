CREATE TABLE IF NOT EXISTS profile_categories (
    profile_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    CONSTRAINT pk_profile_categories PRIMARY KEY (profile_id, category_id),
    CONSTRAINT fk_profile_categories_profile FOREIGN KEY (profile_id) REFERENCES profiles(id) ON DELETE CASCADE,
    CONSTRAINT fk_profile_categories_category FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE CASCADE
);

INSERT INTO profile_categories (profile_id, category_id)
SELECT p.id, c.id
FROM profiles p
JOIN categories c ON c.name IN (
    'Docker',
    'CI / CD',
    'Linux & réseau',
    'Kubernetes',
    'Infra as Code',
    'Cloud',
    'Observabilité',
    'Fiabilité'
)
WHERE p.code = 'DEVOPS_CLOUD'
  AND NOT EXISTS (
      SELECT 1
      FROM profile_categories pc
      WHERE pc.profile_id = p.id
        AND pc.category_id = c.id
  );

INSERT INTO profile_categories (profile_id, category_id)
SELECT p.id, c.id
FROM profiles p
JOIN categories c ON c.name NOT IN (
    'Linux & réseau',
    'Kubernetes',
    'Infra as Code',
    'Cloud',
    'Observabilité',
    'Fiabilité'
)
WHERE p.code = 'DEVELOPER'
  AND NOT EXISTS (
      SELECT 1
      FROM profile_categories pc
      WHERE pc.profile_id = p.id
        AND pc.category_id = c.id
  );

INSERT INTO profile_categories (profile_id, category_id)
SELECT DISTINCT p.id, cc.category_id
FROM profiles p
JOIN challenge_profiles cp ON cp.profile_id = p.id
JOIN challenges ch ON ch.id = cp.challenge_id
JOIN challenge_categories cc ON cc.challenge_id = ch.id
WHERE p.code NOT IN ('DEVELOPER', 'DEVOPS_CLOUD')
  AND ch.status = 'VALIDATED'
  AND NOT EXISTS (
      SELECT 1
      FROM profile_categories pc
      WHERE pc.profile_id = p.id
        AND pc.category_id = cc.category_id
  );
