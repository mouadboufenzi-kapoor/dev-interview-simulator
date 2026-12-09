package com.interview.simulator.admin.generation;

import com.interview.simulator.profile.entity.Profile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfilePromptDomainTest {

    @Test
    void guidelinesIgnoreLesProfilsSansConsigne() {
        Profile developer = new Profile("DEVELOPER", "Développeur", "Développement logiciel.");
        Profile blank = new Profile("DATA", "Data", "Données.");
        blank.setGenerationGuidelines("   ");

        assertNull(ProfilePromptDomain.guidelines(List.of()));
        assertNull(ProfilePromptDomain.guidelines(List.of(developer, blank)));
    }

    @Test
    void guidelinesReunitLesConsignesNonVides() {
        Profile developer = new Profile("DEVELOPER", "Développeur", "Développement logiciel.");
        Profile data = new Profile("DATA", "Data", "Données.");
        data.setGenerationGuidelines("Consigne Data.");
        Profile devops = new Profile("DEVOPS_CLOUD", "DevOps & Cloud", "Infrastructure.");
        devops.setGenerationGuidelines("Consigne DevOps.");

        assertEquals("Consigne Data.\nConsigne DevOps.",
                ProfilePromptDomain.guidelines(List.of(devops, developer, data)));
    }

    @Test
    void developerSeulEstDetecte() {
        Profile developer = new Profile("DEVELOPER", "Développeur", "Développement logiciel.");

        assertTrue(ProfilePromptDomain.isDeveloperOnly(List.of(developer)));
        assertFalse(ProfilePromptDomain.isDeveloperOnly(List.of(
                developer, new Profile("DEVOPS_CLOUD", "DevOps & Cloud", "Infrastructure."))));
        assertFalse(ProfilePromptDomain.isDeveloperOnly(List.of()));
    }

    @Test
    void describeUtiliseNomEtDescription() {
        Profile devops = new Profile("DEVOPS_CLOUD", "DevOps & Cloud", "Infrastructure et fiabilité.");
        Profile sansDescription = new Profile("DATA", "Data", "  ");

        assertEquals("Data\nDevOps & Cloud — Infrastructure et fiabilité.",
                ProfilePromptDomain.describe(List.of(devops, sansDescription)));
    }
}
