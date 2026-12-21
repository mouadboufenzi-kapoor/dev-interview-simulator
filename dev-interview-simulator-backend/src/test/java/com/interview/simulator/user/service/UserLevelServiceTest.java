package com.interview.simulator.user.service;

import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.dto.ProfileLevelResponse;
import com.interview.simulator.user.dto.UserLevelResponse;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserLevel;
import com.interview.simulator.user.entity.UserLevelId;
import com.interview.simulator.user.repository.UserLevelRepository;
import com.interview.simulator.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserLevelServiceTest {

    @Mock private SimulationRepository simulationRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserLevelRepository userLevelRepository;
    @Mock private ProfileRepository profileRepository;
    @Mock private ProfileService profileService;
    @Mock private UserResolver userResolver;

    @InjectMocks private UserLevelService userLevelService;

    // ---- isLevelValidated ----

    @Test
    void fewerThanThirtyAnswersKeepJunior() {
        assertFalse(UserLevelService.isLevelValidated(levelWindow(29, 29, 3), UserLevelService.JUNIOR_RULE));
        assertFalse(UserLevelService.isLevelValidated(UserLevelService.LevelWindow.EMPTY, UserLevelService.JUNIOR_RULE));
        assertEquals(DifficultyLevel.JUNIOR,
                UserLevelService.levelFromWindows(Map.of(DifficultyLevel.JUNIOR, levelWindow(29, 29, 3))));
    }

    @Test
    void exactlySeventyPercentValidates() {
        assertTrue(UserLevelService.isLevelValidated(levelWindow(21, 30, 3), UserLevelService.JUNIOR_RULE));
    }

    @Test
    void belowSeventyPercentDoesNotValidate() {
        assertFalse(UserLevelService.isLevelValidated(levelWindow(20, 30, 3), UserLevelService.JUNIOR_RULE));
    }

    @Test
    void fewerThanThreeThemesDoesNotValidate() {
        assertFalse(UserLevelService.isLevelValidated(levelWindow(30, 30, 2), UserLevelService.JUNIOR_RULE));
    }

    @Test
    void seniorTrackNeedsSixtyAnswersSeventyFivePercentAndFourThemes() {
        assertFalse(UserLevelService.isLevelValidated(levelWindow(21, 30, 3), UserLevelService.SENIOR_TRACK_RULE));
        assertFalse(UserLevelService.isLevelValidated(levelWindow(44, 60, 4), UserLevelService.SENIOR_TRACK_RULE));
        assertFalse(UserLevelService.isLevelValidated(levelWindow(60, 60, 3), UserLevelService.SENIOR_TRACK_RULE));
        assertTrue(UserLevelService.isLevelValidated(levelWindow(45, 60, 4), UserLevelService.SENIOR_TRACK_RULE));
    }

    @Test
    void intermediateWindowAtJuniorRuleDoesNotPromoteToSenior() {
        assertEquals(DifficultyLevel.JUNIOR,
                UserLevelService.levelFromWindows(Map.of(DifficultyLevel.INTERMEDIATE, levelWindow(21, 30, 3))));
    }

    @Test
    void validatedJuniorMovesUserToIntermediate() {
        assertEquals(DifficultyLevel.INTERMEDIATE,
                UserLevelService.levelFromWindows(Map.of(DifficultyLevel.JUNIOR, levelWindow(21, 30, 3))));
    }

    @Test
    void validatedIntermediateWithoutJuniorCountsLowerAsValidated() {
        Map<DifficultyLevel, UserLevelService.LevelWindow> windows = new java.util.EnumMap<>(DifficultyLevel.class);
        windows.put(DifficultyLevel.INTERMEDIATE, levelWindow(45, 60, 4));
        assertEquals(DifficultyLevel.ADVANCED, UserLevelService.levelFromWindows(windows));
    }

    @Test
    void levelNeverGoesDown() {
        assertEquals(DifficultyLevel.INTERMEDIATE,
                UserLevelService.highestOf(DifficultyLevel.INTERMEDIATE, DifficultyLevel.JUNIOR));
        assertEquals(DifficultyLevel.INTERMEDIATE,
                UserLevelService.highestOf(DifficultyLevel.INTERMEDIATE, DifficultyLevel.INTERMEDIATE));
        assertEquals(DifficultyLevel.ADVANCED,
                UserLevelService.highestOf(DifficultyLevel.INTERMEDIATE, DifficultyLevel.ADVANCED));
    }

    @Test
    void validatedSeniorCapsAtSenior() {
        Map<DifficultyLevel, UserLevelService.LevelWindow> windows = new java.util.EnumMap<>(DifficultyLevel.class);
        windows.put(DifficultyLevel.ADVANCED, levelWindow(45, 60, 4));
        assertEquals(DifficultyLevel.ADVANCED, UserLevelService.levelFromWindows(windows));
        assertNull(UserLevelService.nextLevelOf(DifficultyLevel.ADVANCED));
    }

    // ---- highestOf / nextLevelOf via updateStoredLevel ----

    @Test
    void failingAtHigherLevelKeepsCurrentLevel() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        when(user.getLevel()).thenReturn(DifficultyLevel.INTERMEDIATE);
        Profile developer = profile(1L, "DEVELOPER");
        when(simulationRepository.findRecentAnswerCorrectness(8L, "JUNIOR", 30, 1L))
                .thenReturn(List.of());
        when(simulationRepository.findRecentAnswerCorrectness(8L, "INTERMEDIATE", 60, 1L))
                .thenReturn(List.of());
        when(simulationRepository.findRecentAnswerCorrectness(8L, "ADVANCED", 60, 1L))
                .thenReturn(window(4, 30));

        userLevelService.updateStoredLevel(user, developer);

        verify(user, never()).setLevel(any());
        verify(userRepository, never()).save(any());
    }

    // ---- getCurrentProgress / endpoint ----

    @Test
    void progressReturnsExpectedFieldsForAuthenticatedUser() {
        // Use lenient stubbing to avoid Mockito strictness argument mismatch
        lenient().when(simulationRepository.findRecentAnswerCorrectness(
                        any(Long.class), any(String.class), any(int.class), any(Long.class)))
                .thenReturn(window(9, 12));
        lenient().when(simulationRepository.countRecentAnswerCategories(
                        any(Long.class), any(String.class), any(int.class), any(Long.class)))
                .thenReturn(2);
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user))
                .thenReturn(profile(1L, "DEVELOPER"));
        when(userLevelRepository.findById(new UserLevelId(8L, 1L)))
                .thenReturn(Optional.of(userLevel(8L, 1L, DifficultyLevel.JUNIOR)));

        UserLevelResponse response = userLevelService.getCurrentProgress(null);

        assertEquals("JUNIOR", response.currentLevel());
        assertEquals("INTERMEDIATE", response.nextLevel());
        assertEquals(12, response.answeredCount());
        assertEquals(30, response.windowSize());
        assertEquals(75, response.successRatePercent());
        assertEquals(70, response.requiredSuccessRate());
        assertEquals(2, response.categoryCount());
        assertEquals(3, response.requiredCategoryCount());
    }

    @Test
    void progressIsMeasuredOnCurrentLevelQuestions() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user)).thenReturn(profile(1L, "DEVELOPER"));
        when(simulationRepository.findRecentAnswerCorrectness(8L, "JUNIOR", 30, 1L)).thenReturn(window(7, 10));
        when(simulationRepository.countRecentAnswerSimulations(8L, "JUNIOR", 30, 1L)).thenReturn(1);

        UserLevelResponse response = userLevelService.getCurrentProgress(null);

        assertEquals(10, response.answeredCount());
        assertEquals(1, response.simulationCount());
        assertEquals(70, response.successRatePercent());
        verify(simulationRepository, never()).findRecentAnswerCorrectness(8L, "INTERMEDIATE", 60, 1L);
    }

    @Test
    void progressRejectsUnauthenticatedCaller() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class, () -> userLevelService.getCurrentProgress(null));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
    }

    @Test
    void twoProfilesKeepIndependentLevels() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        Profile developer = profile(1L, "DEVELOPER");
        Profile data = profile(2L, "DATA");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(1L, user)).thenReturn(developer);
        when(profileService.resolveDashboardProfile(2L, user)).thenReturn(data);
        when(userLevelRepository.findById(new UserLevelId(8L, 1L)))
                .thenReturn(Optional.of(userLevel(8L, 1L, DifficultyLevel.ADVANCED)));
        when(userLevelRepository.findById(new UserLevelId(8L, 2L)))
                .thenReturn(Optional.of(userLevel(8L, 2L, DifficultyLevel.JUNIOR)));

        assertEquals("ADVANCED", userLevelService.getCurrentProgress(1L).currentLevel());
        assertEquals("JUNIOR", userLevelService.getCurrentProgress(2L).currentLevel());
    }

    @Test
    void windowQueryReceivesTheProfileId() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        Profile data = profile(2L, "DATA");

        userLevelService.updateStoredLevel(user, data);

        verify(simulationRepository).findRecentAnswerCorrectness(8L, "JUNIOR", 30, 2L);
        verify(simulationRepository).findRecentAnswerCorrectness(8L, "INTERMEDIATE", 60, 2L);
        verify(simulationRepository).findRecentAnswerCorrectness(8L, "ADVANCED", 60, 2L);
    }

    @Test
    void developerUpdateMirrorsLevelIntoUsersTable() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        Profile developer = profile(1L, "DEVELOPER");
        when(simulationRepository.findRecentAnswerCorrectness(8L, "JUNIOR", 30, 1L))
                .thenReturn(window(30, 30));
        stubThemeCount(3);
        when(simulationRepository.findRecentAnswerCorrectness(8L, "INTERMEDIATE", 60, 1L))
                .thenReturn(List.of());
        when(simulationRepository.findRecentAnswerCorrectness(8L, "ADVANCED", 60, 1L))
                .thenReturn(List.of());
        ArgumentCaptor<UserLevel> captor = ArgumentCaptor.forClass(UserLevel.class);

        userLevelService.updateStoredLevel(user, developer);

        verify(userLevelRepository).save(captor.capture());
        assertEquals(DifficultyLevel.INTERMEDIATE, captor.getValue().getLevel());
        assertEquals(new UserLevelId(8L, 1L), captor.getValue().getId());
        verify(user).setLevel(DifficultyLevel.INTERMEDIATE);
        verify(userRepository).save(user);
    }

    @Test
    void otherProfileUpdateDoesNotTouchUsersTable() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        Profile data = profile(2L, "DATA");
        when(simulationRepository.findRecentAnswerCorrectness(8L, "JUNIOR", 30, 2L))
                .thenReturn(window(30, 30));
        stubThemeCount(3);
        when(simulationRepository.findRecentAnswerCorrectness(8L, "INTERMEDIATE", 60, 2L))
                .thenReturn(List.of());
        when(simulationRepository.findRecentAnswerCorrectness(8L, "ADVANCED", 60, 2L))
                .thenReturn(List.of());

        userLevelService.updateStoredLevel(user, data);

        verify(userLevelRepository).save(any(UserLevel.class));
        verify(user, never()).setLevel(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void missingUserLevelRowMeansJunior() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user))
                .thenReturn(profile(1L, "DEVELOPER"));

        UserLevelResponse response = userLevelService.getCurrentProgress(null);

        assertEquals("JUNIOR", response.currentLevel());
        assertEquals("INTERMEDIATE", response.nextLevel());
        assertEquals(0, response.answeredCount());
    }

    @Test
    void storedLevelNeverGoesDown() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        Profile data = profile(2L, "DATA");
        when(userLevelRepository.findById(new UserLevelId(8L, 2L)))
                .thenReturn(Optional.of(userLevel(8L, 2L, DifficultyLevel.ADVANCED)));
        when(simulationRepository.findRecentAnswerCorrectness(8L, "JUNIOR", 30, 2L))
                .thenReturn(window(30, 30));
        stubThemeCount(3);
        when(simulationRepository.findRecentAnswerCorrectness(8L, "INTERMEDIATE", 60, 2L))
                .thenReturn(List.of());
        when(simulationRepository.findRecentAnswerCorrectness(8L, "ADVANCED", 60, 2L))
                .thenReturn(List.of());

        userLevelService.updateStoredLevel(user, data);

        verify(userLevelRepository, never()).save(any(UserLevel.class));
    }

    @Test
    void missingProfileIdResolvesDeveloperProfile() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user))
                .thenReturn(profile(1L, "DEVELOPER"));
        when(userLevelRepository.findById(new UserLevelId(8L, 1L)))
                .thenReturn(Optional.of(userLevel(8L, 1L, DifficultyLevel.INTERMEDIATE)));

        UserLevelResponse response = userLevelService.getCurrentProgress(null);

        assertEquals("INTERMEDIATE", response.currentLevel());
        assertEquals("ADVANCED", response.nextLevel());
        verify(profileService).resolveDashboardProfile(null, user);
    }

    @Test
    void profileLevelsIncludeStartedProfilesAndActiveProfile() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(8L);
        Profile developer = profile(1L, "DEVELOPER");
        developer.setDisplayOrder(1);
        Profile data = profile(2L, "DATA");
        data.setDisplayOrder(2);
        Profile qa = profile(3L, "QA");
        qa.setDisplayOrder(3);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user)).thenReturn(qa);
        when(simulationRepository.findDistinctProfileIdsByUserId(8L))
                .thenReturn(List.of(1L, 2L));
        when(profileRepository.findAllById(any()))
                .thenReturn(List.of(data, qa, developer));
        when(userLevelRepository.findAllById(any())).thenReturn(List.of(
                userLevel(8L, 1L, DifficultyLevel.ADVANCED),
                userLevel(8L, 2L, DifficultyLevel.INTERMEDIATE)));

        List<ProfileLevelResponse> response = userLevelService.getProfileLevels();

        assertEquals(List.of(1L, 2L, 3L),
                response.stream().map(ProfileLevelResponse::profileId).toList());
        assertEquals(List.of("ADVANCED", "INTERMEDIATE", "JUNIOR"),
                response.stream().map(ProfileLevelResponse::level).toList());
    }

    @Test
    void profileLevelsRejectUnauthenticatedCaller() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class,
                () -> userLevelService.getProfileLevels());

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatus());
    }

    // ---- helpers ----

    private static Profile profile(Long id, String code) {
        Profile profile = new Profile(code, code, null);
        ReflectionTestUtils.setField(profile, "id", id);
        return profile;
    }

    private static UserLevel userLevel(Long userId, Long profileId, DifficultyLevel level) {
        return new UserLevel(new UserLevelId(userId, profileId), level);
    }

    private void stubThemeCount(int count) {
        lenient().when(simulationRepository.countRecentAnswerCategories(
                        any(Long.class), any(String.class), any(int.class), any(Long.class)))
                .thenReturn(count);
    }

    private static UserLevelService.LevelWindow levelWindow(int correct, int total, int themes) {
        return new UserLevelService.LevelWindow(window(correct, total), themes);
    }

    private static List<Boolean> window(int correct, int total) {
        List<Boolean> answers = new ArrayList<>();
        for (int index = 0; index < total; index++) {
            answers.add(index < correct);
        }
        return answers;
    }
}