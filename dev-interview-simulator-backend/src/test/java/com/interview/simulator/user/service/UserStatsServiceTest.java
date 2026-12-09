package com.interview.simulator.user.service;

import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.dto.UserStatsResponse;
import com.interview.simulator.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserStatsServiceTest {

    private final UserResolver userResolver = mock(UserResolver.class);
    private final ProfileService profileService = mock(ProfileService.class);

    @Test
    void reportsWeakPointsByCategoryAndSkillWithVolume() {
        User user = new User("tester", "tester@example.com");
        ReflectionTestUtils.setField(user, "id", 7L);
        when(userResolver.currentOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user)).thenReturn(profile(1L));

        SimulationRepository repository = mock(SimulationRepository.class);
        when(repository.findUserSimulationCounts(7L, 1L)).thenAnswer(
                invocation -> new Object[]{new Object[]{2L, 2L}});
        when(repository.findUserAnswerCounts(7L, 1L)).thenAnswer(
                invocation -> new Object[]{new Object[]{10L, 7L}});
        when(repository.findUserCategoryStats(7L, 1L)).thenReturn(java.util.Arrays.asList(
                new Object[]{new Object[]{2L, "Spring Boot", 3L, 0L}},
                new Object[]{new Object[]{1L, "Java", 4L, 2L}}));
        when(repository.findUserSkillStats(7L, 1L)).thenReturn(java.util.Arrays.asList(
                new Object[]{new Object[]{4L, "Problem Solving", 3L, 0L}},
                new Object[]{new Object[]{3L, "Debugging", 4L, 3L}}));
        when(repository.findUserTypeStats(7L, 1L)).thenReturn(java.util.Collections.singletonList(
                new Object[]{new Object[]{"SITUATIONAL_QCM", 7L, 3L}}));
        when(repository.findRecentCompletedSimulationRates(7L, 1L)).thenReturn(List.of());
        when(repository.findCompletedSimulationRateSummary(7L, 1L)).thenAnswer(
                invocation -> new Object[]{new Object[]{42.5, 75.0}});
        when(repository.findRecentSimulationsByUserId(eq(7L), eq(1L), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));
        UserStatsService service = new UserStatsService(userResolver, repository, profileService);

        UserStatsResponse stats = service.getStats(0, 5, null);

        assertEquals(2, stats.byCategory().size());
        assertEquals(2, stats.bySkill().size());
        assertEquals("Problem Solving", stats.bySkill().get(0).name());
        assertEquals("Spring Boot", stats.weakPoints().get(0).name());
        assertEquals("CATEGORY", stats.weakPoints().get(0).source());
        assertEquals(0, stats.weakPoints().get(0).correct());
        assertEquals(3, stats.weakPoints().get(0).answered());
        assertEquals("Problem Solving", stats.weakPoints().get(1).name());
        assertEquals("SKILL", stats.weakPoints().get(1).source());
        assertEquals(0, stats.weakPoints().get(1).correct());
        assertEquals(3, stats.weakPoints().get(1).answered());
        assertEquals("Java", stats.weakPoints().get(2).name());
        assertEquals(2, stats.weakPoints().get(2).correct());
        assertEquals(4, stats.weakPoints().get(2).answered());
        assertEquals(70.0, stats.globalSuccessRate());
        assertEquals(42.0, stats.averageSuccessRate());
        assertEquals(75.0, stats.bestSuccessRate());
        verify(repository).findRecentSimulationsByUserId(eq(7L), eq(1L), any());
    }

    @Test
    void everyStatsQueryReceivesTheSameResolvedProfileId() {
        User user = new User("tester", "tester@example.com");
        ReflectionTestUtils.setField(user, "id", 7L);
        when(userResolver.currentOrNull()).thenReturn(Optional.of(user));
        when(profileService.resolveDashboardProfile(null, user)).thenReturn(profile(1L));

        SimulationRepository repository = mock(SimulationRepository.class);
        when(repository.findUserSimulationCounts(7L, 1L)).thenReturn(new Object[]{0L, 0L});
        when(repository.findUserAnswerCounts(7L, 1L)).thenReturn(new Object[]{0L, 0L});
        when(repository.findCompletedSimulationRateSummary(7L, 1L))
                .thenReturn(new Object[]{null, null});
        when(repository.findRecentSimulationsByUserId(eq(7L), eq(1L), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 5), 0));
        UserStatsService service = new UserStatsService(userResolver, repository, profileService);

        service.getStats(0, 5, null);

        verify(repository).findUserSimulationCounts(7L, 1L);
        verify(repository).findUserAnswerCounts(7L, 1L);
        verify(repository).findUserCategoryStats(7L, 1L);
        verify(repository).findUserSkillStats(7L, 1L);
        verify(repository).findUserTypeStats(7L, 1L);
        verify(repository).findUserDifficultyStats(7L, 1L);
        verify(repository).findRecentCompletedSimulationRates(7L, 1L);
        verify(repository).findCompletedSimulationRateSummary(7L, 1L);
        verify(repository).findRecentSimulationsByUserId(eq(7L), eq(1L), any());
    }

    private Profile profile(Long id) {
        Profile profile = new Profile("DEVELOPER", "Développeur", null);
        ReflectionTestUtils.setField(profile, "id", id);
        return profile;
    }
}
