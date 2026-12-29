package com.interview.simulator.profile.service;

import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.dto.ProfileResponse;
import com.interview.simulator.profile.dto.ProfileTopicsResponse;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.skill.entity.Skill;
import com.interview.simulator.user.entity.User;
import org.springframework.http.HttpStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock private ProfileRepository profileRepository;
    @Mock private ProfilePlacementPositionRepository profilePlacementPositionRepository;
    @Mock private ChallengeRepository challengeRepository;

    @Test
    void multiProfileFlagOffReturnsDeveloperOnlyWithoutCounting() {
        ProfileService service = service(false);
        when(profileRepository.findByCode("DEVELOPER"))
                .thenReturn(Optional.of(profile(1L, "DEVELOPER", "Développeur", 0, false, true)));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertEquals(1, responses.size());
        assertEquals("DEVELOPER", responses.get(0).code());
        assertTrue(responses.get(0).available());
        verifyNoInteractions(challengeRepository);
        verifyNoInteractions(profilePlacementPositionRepository);
    }

    @Test
    void multiProfileFlagOnSortsByDisplayOrderThenName() {
        ProfileService service = service(true);
        when(profilePlacementPositionRepository.findAll()).thenReturn(List.of());
        when(profileRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(
                profile(3L, "ZETA", "Zeta", 1, true, true),
                profile(2L, "BETA", "Beta", 0, true, true),
                profile(1L, "ALPHA", "Alpha", 0, true, true)));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertEquals(List.of("ALPHA", "BETA", "ZETA"),
                responses.stream().map(ProfileResponse::code).toList());
        responses.forEach(response -> assertFalse(response.available()));
    }

    @Test
    void thresholdIsTwentyValidatedQuestionsPerCell() {
        ProfileService service = service(true);
        when(profilePlacementPositionRepository.findAll()).thenReturn(List.of(
                position(1L, 1, DifficultyLevel.JUNIOR, "Java"),
                position(2L, 1, DifficultyLevel.JUNIOR, "Java")));
        when(profileRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(
                profile(1L, "NINETEEN", "Nineteen", 0, true, true),
                profile(2L, "TWENTY", "Twenty", 1, true, true)));
        when(challengeRepository.countCoverageByCategory(1L, DifficultyLevel.JUNIOR, null, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(coverageRow(1L, "Nineteen", "Java", 19L)));
        when(challengeRepository.countCoverageByCategory(2L, DifficultyLevel.JUNIOR, null, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(coverageRow(2L, "Twenty", "Java", 20L)));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertFalse(responses.get(0).available());
        assertTrue(responses.get(1).available());
    }

    @Test
    void announcedUnavailableProfileIsReturnedAndSilentOneIsDropped() {
        ProfileService service = service(true);
        when(profilePlacementPositionRepository.findAll()).thenReturn(List.of());
        when(profileRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(
                profile(1L, "SOON", "Bientôt", 0, true, true),
                profile(2L, "HIDDEN", "Caché", 1, false, true)));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertEquals(1, responses.size());
        assertEquals("SOON", responses.get(0).code());
        assertFalse(responses.get(0).available());
        assertTrue(responses.get(0).announced());
    }

    @Test
    void profileWithoutPositionsIsUnavailable() {
        ProfileService service = service(true);
        when(profilePlacementPositionRepository.findAll()).thenReturn(List.of());
        when(profileRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(
                profile(1L, "EMPTY", "Vide", 0, true, true)));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertFalse(responses.get(0).available());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void topicsExcludeCategoriesWithoutProfileQuestions() {
        ProfileService service = service(true);
        Profile developer = profile(1L, "DEVELOPER", "Développeur", 0, false, true);
        when(profileRepository.findById(1L)).thenReturn(Optional.of(developer));
        when(challengeRepository.findValidatedCategoriesByProfile(1L))
                .thenReturn(List.of(new Category("Java", "Core")));
        when(challengeRepository.findValidatedSkillsByProfile(1L))
                .thenReturn(List.of(new Skill("Communication", null)));

        ProfileTopicsResponse response = service.getProfileTopics(1L);

        assertEquals(1L, response.profileId());
        assertEquals(List.of("Java"),
                response.categories().stream()
                        .map(category -> category.name()).toList());
        assertEquals(List.of("Communication"),
                response.skills().stream().map(skill -> skill.name()).toList());
    }

    @Test
    void multiProfileFlagOffRejectsTopicsForAnotherProfile() {
        ProfileService service = service(false);
        when(profileRepository.findByCode("DEVELOPER"))
                .thenReturn(Optional.of(profile(1L, "DEVELOPER", "Développeur", 0, false, true)));

        assertThrows(ResourceNotFoundException.class, () -> service.getProfileTopics(2L));
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void defaultProfileStaysAvailableEvenBelowThreshold() {
        ProfileService service = service(true);
        when(profilePlacementPositionRepository.findAll()).thenReturn(List.of(
                position(1L, 1, DifficultyLevel.JUNIOR, "Java")));
        when(profileRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(
                profile(1L, "DEVELOPER", "Développeur", 0, false, true)));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertEquals(1, responses.size());
        assertTrue(responses.get(0).available());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void otherProfileBelowThresholdStaysUnavailable() {
        ProfileService service = service(true);
        when(profilePlacementPositionRepository.findAll()).thenReturn(List.of(
                position(2L, 1, DifficultyLevel.JUNIOR, "Java")));
        when(profileRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(
                profile(2L, "DATA", "Data", 0, true, true)));
        when(challengeRepository.countCoverageByCategory(2L, DifficultyLevel.JUNIOR, null, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(coverageRow(2L, "Data", "Java", 19L)));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertEquals(1, responses.size());
        assertFalse(responses.get(0).available());
    }

    @Test
    void architectureScenariosCountOncePerScenario() {
        ProfileService service = service(true);
        when(profilePlacementPositionRepository.findAll()).thenReturn(List.of(
                position(2L, 1, DifficultyLevel.JUNIOR, "Cloud")));
        when(profileRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(
                profile(2L, "CLOUD", "Cloud", 0, true, true)));
        when(challengeRepository.countCoverageByCategory(2L, DifficultyLevel.JUNIOR, null, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(coverageRow(2L, "Cloud", "Cloud", 19L)));
        when(challengeRepository.countArchitectureCoverageByCategory(
                2L, DifficultyLevel.JUNIOR, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(new Object[]{
                        2L, "Cloud", DifficultyLevel.JUNIOR, ChallengeType.ARCHITECTURE, 11L, "Cloud", 1L}));

        List<ProfileResponse> responses = service.getActiveProfiles();

        assertTrue(responses.get(0).available());
    }

    private Object[] coverageRow(Long profileId, String profileName, String category, long count) {
        return new Object[]{profileId, profileName, DifficultyLevel.JUNIOR,
                ChallengeType.SITUATIONAL_QCM, 10L, category, count};
    }

    @Test
    void selectableProfileUnknownIsNotFound() {
        ProfileService service = service(false);
        when(profileRepository.findById(9L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> service.requireSelectableProfile(9L));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void selectableProfileRefusesInactiveProfile() {
        ProfileService service = service(false);
        when(profileRepository.findById(1L)).thenReturn(Optional.of(
                profile(1L, "DEVELOPER", "Développeur", 0, false, false)));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.requireSelectableProfile(1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void multiProfileFlagOffRefusesAnotherProfile() {
        ProfileService service = service(false);
        when(profileRepository.findById(2L)).thenReturn(Optional.of(
                profile(2L, "DATA", "Data", 0, false, true)));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.requireSelectableProfile(2L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void multiProfileFlagOffAcceptsDeveloper() {
        ProfileService service = service(false);
        when(profileRepository.findById(1L)).thenReturn(Optional.of(
                profile(1L, "DEVELOPER", "Développeur", 0, false, true)));

        assertEquals("DEVELOPER", service.requireSelectableProfile(1L).getCode());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void dashboardWithoutActiveProfileFallsBackToDeveloper() {
        ProfileService service = service(false);
        when(profileRepository.findByCode("DEVELOPER")).thenReturn(Optional.of(
                profile(1L, "DEVELOPER", "Développeur", 0, false, true)));

        Profile resolved = service.resolveDashboardProfile(
                null, new User("tester", "tester@example.com"));

        assertEquals(1L, resolved.getId());
    }

    @Test
    void loginFallsBackToDeveloperWhenActiveProfileIsInactive() {
        ProfileService service = service(false);
        User user = new User("tester", "tester@example.com");
        user.setActiveProfile(profile(2L, "DATA", "Data", 0, false, false));
        when(profileRepository.findByCode("DEVELOPER")).thenReturn(Optional.of(
                profile(1L, "DEVELOPER", "Développeur", 0, false, true)));

        assertEquals("DEVELOPER", service.resolveLoginProfile(user).getCode());
    }

    private ProfileService service(boolean multiEnabled) {
        return new ProfileService(
                profileRepository,
                profilePlacementPositionRepository,
                challengeRepository,
                new ProfileCoverageService(challengeRepository),
                multiEnabled,
                20, 3);
    }

    private Profile profile(Long id, String code, String name, int displayOrder,
                            boolean announced, boolean active) {
        Profile profile = new Profile(code, name, null);
        ReflectionTestUtils.setField(profile, "id", id);
        profile.setDisplayOrder(displayOrder);
        profile.setAnnounced(announced);
        profile.setActive(active);
        return profile;
    }

    private ProfilePlacementPosition position(Long profileId, int displayOrder,
                                              DifficultyLevel difficulty, String categories) {
        return new ProfilePlacementPosition(
                new ProfilePlacementPositionId(profileId, displayOrder),
                difficulty,
                ChallengeType.SITUATIONAL_QCM,
                categories);
    }
}
