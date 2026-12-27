package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.repository.SimulationAnswerRepository;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.entity.UserLevel;
import com.interview.simulator.user.entity.UserLevelId;
import com.interview.simulator.user.repository.UserLevelRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class LaboboToolDataTest {

    private SimulationRepository simulations;
    private ChallengeRepository challenges;
    private ProfileRepository profiles;
    private UserLevelRepository levels;
    private SimulationAnswerRepository answers;
    private LaboboToolData data;
    private Profile developer;
    private Category jpa;

    @BeforeEach
    void setUp() {
        simulations = mock(SimulationRepository.class);
        challenges = mock(ChallengeRepository.class);
        profiles = mock(ProfileRepository.class);
        levels = mock(UserLevelRepository.class);
        answers = mock(SimulationAnswerRepository.class);
        data = new LaboboToolData(simulations, challenges, profiles, levels, answers);
        jpa = mock(Category.class);
        given(jpa.getId()).willReturn(7L);
        given(jpa.getName()).willReturn("JPA Hibernate");
        developer = mock(Profile.class);
        given(developer.getId()).willReturn(1L);
        given(developer.getCode()).willReturn("DEVELOPER");
        given(developer.getName()).willReturn("Développeur");
        given(developer.isActive()).willReturn(true);
        given(developer.getAllowedTypes()).willReturn(Set.of());
        given(developer.getCategories()).willReturn(Set.of(jpa));
        given(profiles.findByCode("DEVELOPER")).willReturn(Optional.of(developer));
    }

    @Test
    void suggestionMatchesCategoryWithoutAccentsOrCaseAndUsesStoredLevel() {
        given(levels.findById(new UserLevelId(42L, 1L)))
                .willReturn(Optional.of(new UserLevel(new UserLevelId(42L, 1L), DifficultyLevel.INTERMEDIATE)));
        given(challenges.countForSuggestion(eq(developer), eq(ChallengeType.SITUATIONAL_QCM),
                eq(DifficultyLevel.INTERMEDIATE), any())).willReturn(40L);

        DebriefNextStep step = data.suggestion(42L, "developer", "jpa hibernate", null).orElseThrow();

        assertEquals(DebriefNextStep.KIND_SUGGESTED, step.kind());
        assertEquals("Lancer JPA Hibernate en Intermédiaire", step.label());
        assertEquals(ChallengeType.SITUATIONAL_QCM, step.simulation().mode());
        assertEquals(DifficultyLevel.INTERMEDIATE, step.simulation().difficulty());
        assertEquals(1L, step.simulation().profileId());
        assertEquals(Set.of(7L), step.simulation().categoryIds());
    }

    @Test
    void infersADockerSimulationForTheProfileTheUserNamed() {
        Category docker = mock(Category.class);
        given(docker.getId()).willReturn(9L);
        given(docker.getName()).willReturn("Docker");
        Category devDocker = mock(Category.class);
        given(devDocker.getId()).willReturn(10L);
        given(devDocker.getName()).willReturn("Docker");
        given(developer.getCategories()).willReturn(Set.of(jpa, devDocker));
        Profile devops = mock(Profile.class);
        given(devops.getId()).willReturn(2L);
        given(devops.getCode()).willReturn("DEVOPS_CLOUD");
        given(devops.getName()).willReturn("DevOps & Cloud");
        given(devops.isActive()).willReturn(true);
        given(devops.getDisplayOrder()).willReturn(2);
        given(devops.getAllowedTypes()).willReturn(Set.of());
        given(devops.getCategories()).willReturn(Set.of(docker));
        given(profiles.findAll()).willReturn(List.of(developer, devops));
        given(profiles.findByCode("DEVOPS_CLOUD")).willReturn(Optional.of(devops));
        given(challenges.countForSuggestion(any(), any(), any(), any())).willReturn(30L);

        DebriefNextStep step = data.inferSuggestion(null,
                "Je suis nul en Docker, je vise un poste DevOps junior.",
                "On peut commencer par une simulation ciblée : Docker en Junior.").orElseThrow();

        assertEquals("Lancer Docker en Junior", step.label());
        assertEquals(2L, step.simulation().profileId());
        assertEquals(Set.of(9L), step.simulation().categoryIds());
    }

    @Test
    void infersNothingWithoutASimulationOrAClearTopic() {
        given(profiles.findAll()).willReturn(List.of(developer));
        given(challenges.countForSuggestion(any(), any(), any(), any())).willReturn(30L);

        assertTrue(data.inferSuggestion(null, "Parle-moi de JPA Hibernate", "C'est un ORM pour Java.").isEmpty());
        assertTrue(data.inferSuggestion(null, "Comment ça marche ?", "Tu lances une simulation et tu réponds.")
                .isEmpty());
        assertEquals("Lancer JPA Hibernate en Junior", data.inferSuggestion(null, "Je bloque sur JPA",
                "Une simulation ciblée t'aidera.").orElseThrow().label());
    }

    @Test
    void infersAPlacementTestButtonForTheNamedProfile() {
        given(profiles.findAll()).willReturn(List.of(developer));

        DebriefNextStep step = data.inferSuggestion(null, "développeur",
                "Alors on commence par le test de niveau : 6 questions en 4 minutes. Tu veux le lancer ?").orElseThrow();

        assertEquals(DebriefNextStep.KIND_PLACEMENT, step.kind());
        assertEquals("Lancer le test de niveau Développeur", step.label());
        assertEquals(1L, step.simulation().profileId());
        assertEquals(null, data.inferSuggestion(null, "salut", "Le test de niveau dure 4 minutes.")
                .orElseThrow().simulation());
    }

    @Test
    void noSuggestionForUnknownCategoryOrEmptyPool() {
        given(challenges.countForSuggestion(any(), any(), any(), any())).willReturn(0L);

        assertTrue(data.suggestion(42L, "DEVELOPER", "Cuisine", null).isEmpty());
        assertTrue(data.suggestion(42L, "DEVELOPER", "JPA Hibernate", "Avancé").isEmpty());
        assertTrue(data.suggestion(42L, "INCONNU", null, null).isEmpty());
    }

    @Test
    void guestSuggestionStartsAtJuniorWithoutReadingLevels() {
        given(challenges.countForSuggestion(any(), any(), eq(DifficultyLevel.JUNIOR), any())).willReturn(12L);

        DebriefNextStep step = data.suggestion(null, "DEVELOPER", null, null).orElseThrow();

        assertEquals("Lancer Développeur en Junior", step.label());
        assertEquals(Set.of(), step.simulation().categoryIds());
    }

    @Test
    void weakCategoriesAreSortedFromWorstToBest() {
        given(simulations.findUserCategoryStats(anyLong(), eq(LaboboToolData.MIN_CATEGORY_ANSWERS)))
                .willReturn(List.of(
                        new Object[]{"DEVELOPER", "Git", 10L, 9L},
                        new Object[]{"DEVELOPER", "JPA Hibernate", 13L, 5L}));

        String result = data.weakCategories(42L);

        assertTrue(result.startsWith("DEVELOPER · JPA Hibernate : 38 %"));
    }

    @Test
    void parsesFrenchAndEnglishLevels() {
        assertEquals(Optional.of(DifficultyLevel.JUNIOR), LaboboToolData.parseLevel("Débutant"));
        assertEquals(Optional.of(DifficultyLevel.INTERMEDIATE), LaboboToolData.parseLevel("intermédiaire"));
        assertEquals(Optional.of(DifficultyLevel.ADVANCED), LaboboToolData.parseLevel("Avancé"));
        assertEquals(Optional.of(DifficultyLevel.ADVANCED), LaboboToolData.parseLevel("senior"));
        assertTrue(LaboboToolData.parseLevel("expert").isEmpty());
    }

    @Test
    void planStartsWithWeakestCategoriesThenUntestedOnesAndEndsWithAGeneralSimulation() {
        Category git = mock(Category.class);
        given(git.getName()).willReturn("Git");
        given(developer.getCategories()).willReturn(Set.of(jpa, git));
        given(challenges.countCatalogueByCategory(developer)).willReturn(List.of(
                new Object[]{"Git", DifficultyLevel.JUNIOR, 30L},
                new Object[]{"JPA Hibernate", DifficultyLevel.JUNIOR, 20L},
                new Object[]{"Docker", DifficultyLevel.JUNIOR, 25L},
                new Object[]{"Kafka", DifficultyLevel.JUNIOR, 2L},
                new Object[]{"Java", DifficultyLevel.INTERMEDIATE, 50L}));
        given(simulations.findUserCategoryStats(42L, LaboboToolData.MIN_CATEGORY_ANSWERS)).willReturn(List.of(
                new Object[]{"DEVELOPER", "Git", 10L, 9L},
                new Object[]{"DEVELOPER", "JPA Hibernate", 13L, 5L},
                new Object[]{"DEVOPS_CLOUD", "Docker", 10L, 1L}));
        given(challenges.countForSuggestion(any(), any(), any(), any())).willReturn(20L);

        LaboboToolData.PreparationPlan plan = data.plan(42L, "DEVELOPER", 4);

        assertEquals("""
                Plan Développeur sur 4 jours, niveau Junior :
                Jour 1 : JPA Hibernate (38 % de réussite, 20 questions)
                Jour 2 : Docker (pas encore testé, 25 questions)
                Jour 3 : Git (90 % de réussite, 30 questions)
                Jour 4 : simulation générale Junior pour te mettre en conditions.""", plan.text());
        assertEquals("Lancer JPA Hibernate en Junior", plan.firstDay().orElseThrow().label());
    }

    @Test
    void historyAndMistakeLimitsStayBounded() {
        given(simulations.findRecentCompletedSimulations(42L, LaboboToolData.MAX_HISTORY)).willReturn(List.of(
                new Object[]{java.sql.Timestamp.valueOf("2026-12-20 10:00:00"), "Développeur", "SITUATIONAL_QCM",
                        "INTERMEDIATE", false, 10L, 6L},
                new Object[]{java.sql.Timestamp.valueOf("2026-12-18 10:00:00"), "Développeur", null, null, true, 6L, 3L}));

        assertEquals("""
                20/12 · Développeur · QCM Intermédiaire · 6/10 (60 %)
                18/12 · Développeur · Test de niveau · 3/6 (50 %)""", data.history(42L, 50));
        assertEquals("Aucune erreur récente sur « Docker ».", data.recentMistakes(42L, "Docker", 99));
        data.recentMistakes(42L, "50%_", null);
        org.mockito.Mockito.verify(simulations)
                .findRecentWrongAnswerIds(42L, "%Docker%", LaboboToolData.MAX_MISTAKES);
        org.mockito.Mockito.verify(simulations)
                .findRecentWrongAnswerIds(42L, "%50%", LaboboToolData.DEFAULT_MISTAKES);
    }
}
