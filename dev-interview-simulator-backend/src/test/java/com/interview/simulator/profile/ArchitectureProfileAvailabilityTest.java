package com.interview.simulator.profile;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.profile.entity.Profile;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Garde-fou P4.2 : la migration ouvre ARCHITECTURE aux cinq profils non-DEVELOPER,
 * sans jamais toucher DEVELOPER ni modifier le schéma.
 */
class ArchitectureProfileAvailabilityTest {

    private static final String MIGRATION =
            "/db/migration/V48__add_architecture_to_non_developer_profiles.sql";
    private static final String[] TARGET_CODES = {
            "DEVOPS_CLOUD",
            "CYBERSECURITY",
            "DATA_SCIENCE",
            "IT_PROJECT_MANAGER",
            "AI_ENGINEER"
    };

    @Test
    void migrationIsDataOnlyAndScopedToTheFiveNonDeveloperProfiles() throws Exception {
        String sql = readMigration();
        String statements = sql.replaceAll("(?m)--.*$", "");
        String upper = statements.toUpperCase();

        assertFalse(upper.contains("DELETE"), "aucun DELETE attendu");
        assertFalse(upper.contains("UPDATE"), "aucun UPDATE attendu");
        assertFalse(upper.contains("ALTER TABLE"), "aucun changement de schéma attendu");
        assertFalse(upper.contains("CREATE "), "aucun changement de schéma attendu");
        assertTrue(upper.contains("INSERT INTO PROFILE_CHALLENGE_TYPES"));
        assertTrue(upper.contains("NOT EXISTS"));
        assertTrue(statements.contains("'ARCHITECTURE'"));
        assertFalse(statements.contains("'DEVELOPER'"), "DEVELOPER ne doit pas être ciblé");
        for (String code : TARGET_CODES) {
            assertTrue(statements.contains("'" + code + "'"), "profil manquant : " + code);
        }
    }

    @Test
    void developerKeepsEveryTypeWhileRestrictedProfilesStayLimited() {
        Profile developer = new Profile("DEVELOPER", "Développeur", null);
        assertTrue(Profile.allowsType(developer, ChallengeType.ARCHITECTURE),
                "un ensemble vide autorise toujours tous les types");

        Profile cyber = new Profile("CYBERSECURITY", "Cybersécurité", null);
        cyber.getAllowedTypes().add(ChallengeType.SITUATIONAL_QCM);
        assertFalse(Profile.allowsType(cyber, ChallengeType.ARCHITECTURE));

        cyber.getAllowedTypes().add(ChallengeType.ARCHITECTURE);
        assertTrue(Profile.allowsType(cyber, ChallengeType.ARCHITECTURE));
    }

    private String readMigration() throws Exception {
        try (InputStream stream = getClass().getResourceAsStream(MIGRATION)) {
            assertNotNull(stream, "migration introuvable sur le classpath : " + MIGRATION);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
