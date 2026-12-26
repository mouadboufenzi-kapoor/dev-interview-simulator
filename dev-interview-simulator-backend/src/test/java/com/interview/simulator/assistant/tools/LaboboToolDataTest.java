package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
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
    private LaboboToolData data;
    private Profile developer;
    private Category jpa;

    @BeforeEach
    void setUp() {
        simulations = mock(SimulationRepository.class);
        challenges = mock(ChallengeRepository.class);
        profiles = mock(ProfileRepository.class);
        levels = mock(UserLevelRepository.class);
        data = new LaboboToolData(simulations, challenges, profiles, levels);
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
}
