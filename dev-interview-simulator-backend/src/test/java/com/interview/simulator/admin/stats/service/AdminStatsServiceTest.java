package com.interview.simulator.admin.stats.service;

import com.interview.simulator.admin.stats.dto.AdminStatsResponse;
import com.interview.simulator.admin.stats.dto.ProfileStatsResponse;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.challenge.repository.InterviewScenarioRepository;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.entity.SimulationStatus;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.repository.UserRepository;
import com.interview.simulator.user.service.UserResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminStatsServiceTest {

    @Mock private ChallengeRepository challengeRepository;
    @Mock private ProfileRepository profileRepository;
    @Mock private InterviewScenarioRepository interviewScenarioRepository;
    @Mock private SimulationRepository simulationRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks private AdminStatsService adminStatsService;

    @Test
    void placementCountersAreSeparateFromExistingOnes() {
        when(simulationRepository.count()).thenReturn(40L);
        when(simulationRepository.countByStatus(SimulationStatus.COMPLETED)).thenReturn(25L);
        when(simulationRepository.countByPlacementTrue()).thenReturn(12L);
        when(simulationRepository.countByPlacementTrueAndStatus(SimulationStatus.COMPLETED))
                .thenReturn(7L);
        when(simulationRepository.countByPlacementTrueAndUserUsername(UserResolver.GUEST_USERNAME))
                .thenReturn(9L);

        AdminStatsResponse response = adminStatsService.getStats();

        assertEquals(40L, response.totalSimulations());
        assertEquals(25L, response.completedSimulations());
        assertEquals(12L, response.placementSimulations());
        assertEquals(7L, response.placementCompleted());
        assertEquals(9L, response.guestPlacementSimulations());
    }

    @Test
    void profileStatsAreSplitPerProfile() {
        when(profileRepository.findAllByOrderByNameAsc())
                .thenReturn(List.of(profile(1L, "DEVELOPER", "Développeur"), profile(2L, "ARCHITECT", "Architecte")));
        when(challengeRepository.countByProfileAndStatus()).thenReturn(List.of(
                new Object[]{1L, ContentStatus.DRAFT, 2L},
                new Object[]{1L, ContentStatus.VALIDATED, 5L},
                new Object[]{1L, ContentStatus.ARCHIVED, 1L},
                new Object[]{2L, ContentStatus.VALIDATED, 3L}));
        when(simulationRepository.countByProfileAndStatus()).thenReturn(List.of(
                new Object[]{1L, SimulationStatus.COMPLETED, 4L, 2L},
                new Object[]{1L, SimulationStatus.IN_PROGRESS, 1L, 0L},
                new Object[]{1L, SimulationStatus.ABANDONED, 1L, 0L},
                new Object[]{2L, SimulationStatus.IN_PROGRESS, 2L, 1L}));

        AdminStatsResponse response = adminStatsService.getStats();

        assertEquals(2, response.byProfile().size());
        ProfileStatsResponse developer = response.byProfile().get(0);
        assertEquals("DEVELOPER", developer.profileCode());
        assertEquals(8L, developer.totalChallenges());
        assertEquals(2L, developer.challengesDraft());
        assertEquals(5L, developer.challengesValidated());
        assertEquals(1L, developer.challengesArchived());
        assertEquals(6L, developer.totalSimulations());
        assertEquals(4L, developer.completedSimulations());
        assertEquals(1L, developer.inProgressSimulations());
        assertEquals(1L, developer.abandonedSimulations());
        assertEquals(2L, developer.placementSimulations());

        ProfileStatsResponse architect = response.byProfile().get(1);
        assertEquals(3L, architect.totalChallenges());
        assertEquals(0L, architect.challengesDraft());
        assertEquals(3L, architect.challengesValidated());
        assertEquals(0L, architect.challengesArchived());
        assertEquals(2L, architect.totalSimulations());
        assertEquals(0L, architect.completedSimulations());
        assertEquals(2L, architect.inProgressSimulations());
        assertEquals(1L, architect.placementSimulations());
    }

    @Test
    void profileWithoutDataHasZeroCounters() {
        when(profileRepository.findAllByOrderByNameAsc())
                .thenReturn(List.of(profile(3L, "EMPTY", "Vide")));

        AdminStatsResponse response = adminStatsService.getStats();

        assertEquals(1, response.byProfile().size());
        ProfileStatsResponse empty = response.byProfile().get(0);
        assertEquals(0L, empty.totalChallenges());
        assertEquals(0L, empty.challengesValidated());
        assertEquals(0L, empty.totalSimulations());
        assertEquals(0L, empty.placementSimulations());
    }

    @Test
    void challengeLinkedToTwoProfilesIsCountedInEachProfile() {
        when(profileRepository.findAllByOrderByNameAsc())
                .thenReturn(List.of(profile(1L, "DEVELOPER", "Développeur"), profile(2L, "ARCHITECT", "Architecte")));
        when(challengeRepository.countByProfileAndStatus()).thenReturn(List.<Object[]>of(
                new Object[]{1L, ContentStatus.VALIDATED, 1L},
                new Object[]{2L, ContentStatus.VALIDATED, 1L}));

        AdminStatsResponse response = adminStatsService.getStats();

        assertEquals(1L, response.byProfile().get(0).totalChallenges());
        assertEquals(1L, response.byProfile().get(1).totalChallenges());
    }

    @Test
    void profileBreakdownDoesNotChangeGlobalTotals() {
        when(profileRepository.findAllByOrderByNameAsc())
                .thenReturn(List.of(profile(1L, "DEVELOPER", "Développeur")));
        when(challengeRepository.count()).thenReturn(10L);
        when(simulationRepository.count()).thenReturn(40L);
        when(simulationRepository.countByStatus(SimulationStatus.COMPLETED)).thenReturn(25L);
        when(challengeRepository.countByProfileAndStatus()).thenReturn(List.<Object[]>of(
                new Object[]{1L, ContentStatus.VALIDATED, 3L}));
        when(simulationRepository.countByProfileAndStatus()).thenReturn(List.<Object[]>of(
                new Object[]{1L, SimulationStatus.COMPLETED, 3L, 1L}));

        AdminStatsResponse response = adminStatsService.getStats();

        assertEquals(10L, response.totalChallenges());
        assertEquals(40L, response.totalSimulations());
        assertEquals(25L, response.completedSimulations());
        assertEquals(3L, response.byProfile().get(0).totalSimulations());
    }

    private static Profile profile(Long id, String code, String name) {
        Profile profile = new Profile(code, name, null);
        ReflectionTestUtils.setField(profile, "id", id);
        return profile;
    }
}
