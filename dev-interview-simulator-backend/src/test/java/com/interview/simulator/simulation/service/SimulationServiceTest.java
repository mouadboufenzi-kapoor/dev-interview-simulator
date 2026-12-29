package com.interview.simulator.simulation.service;

import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.entity.InterviewScenario;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.challenge.repository.InterviewScenarioRepository;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.dto.SimulationResponse;
import com.interview.simulator.simulation.dto.StartSimulationRequest;
import com.interview.simulator.simulation.entity.Simulation;
import com.interview.simulator.simulation.repository.SimulationAnswerRepository;
import com.interview.simulator.simulation.repository.SimulationChallengeRepository;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SimulationServiceTest {

    @Mock private SimulationRepository simulationRepository;
    @Mock private ChallengeRepository challengeRepository;
    @Mock private UserResolver userResolver;
    @Mock private SimulationChallengeRepository simulationChallengeRepository;
    @Mock private InterviewScenarioRepository interviewScenarioRepository;
    @Mock private ProfileRepository profileRepository;
    @Mock private ProfilePlacementPositionRepository profilePlacementPositionRepository;
    @Mock private SimulationAnswerRepository simulationAnswerRepository;

    @InjectMocks private SimulationService simulationService;

    @Test
    void startArchitectureSimulationIncludesEveryStepFromSelectedScenario() {
        User user = new User("guest", "guest@example.test");
        Profile developer = stubDefaultProfile();
        InterviewScenario scenario = scenario(1L, "Platform design");
        List<Challenge> steps = List.of(
                challenge(scenario, 1, "Step one"),
                challenge(scenario, 2, "Step two"),
                challenge(scenario, 3, "Step three"),
                challenge(scenario, 4, "Step four"),
                challenge(scenario, 5, "Step five"),
                challenge(scenario, 6, "Step six")
        );
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(interviewScenarioRepository.findByModeAndActiveTrue(ChallengeType.ARCHITECTURE))
                .thenReturn(List.of(scenario));
        when(challengeRepository.findScenarioChallenges(
                eq(ChallengeType.ARCHITECTURE), eq(DifficultyLevel.INTERMEDIATE), eq(developer),
                eq(ContentStatus.VALIDATED), eq(scenario))).thenReturn(steps);
        when(simulationRepository.save(any(Simulation.class))).thenAnswer(invocation -> {
            Simulation simulation = invocation.getArgument(0);
            ReflectionTestUtils.setField(simulation, "id", 11L);
            return simulation;
        });

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.ARCHITECTURE, DifficultyLevel.INTERMEDIATE, null,
                Set.of(), Set.of(), null, null));

        assertEquals(6, response.challenges().size());
        assertEquals(List.of(1, 2, 3, 4, 5, 6), response.challenges().stream()
                .map(challenge -> challenge.stepOrder()).toList());
    }

    @Test
    void startArchitectureSimulationAcceptsANonDeveloperProfileAllowedForTheType() {
        User user = new User("guest", "guest@example.test");
        Profile cyber = new Profile("CYBERSECURITY", "Cybersécurité", null);
        ReflectionTestUtils.setField(cyber, "id", 9L);
        cyber.getAllowedTypes().add(ChallengeType.SITUATIONAL_QCM);
        cyber.getAllowedTypes().add(ChallengeType.ARCHITECTURE);
        InterviewScenario scenario = scenario(4L, "Incident réponse");
        List<Challenge> steps = List.of(
                challenge(scenario, 1, "Qualifier"),
                challenge(scenario, 2, "Contenir"));
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(9L)).thenReturn(Optional.of(cyber));
        when(interviewScenarioRepository.findByModeAndActiveTrue(ChallengeType.ARCHITECTURE))
                .thenReturn(List.of(scenario));
        when(challengeRepository.findScenarioChallenges(
                eq(ChallengeType.ARCHITECTURE), eq(DifficultyLevel.INTERMEDIATE), eq(cyber),
                eq(ContentStatus.VALIDATED), eq(scenario))).thenReturn(steps);
        stubSimulationSave(51L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.ARCHITECTURE, DifficultyLevel.INTERMEDIATE, 9L,
                Set.of(), Set.of(), null, false));

        assertEquals(ChallengeType.ARCHITECTURE, response.mode());
        assertEquals(List.of(1, 2), response.challenges().stream()
                .map(challenge -> challenge.stepOrder()).toList());
    }

    @Test
    void startArchitectureSimulationRejectsAProfileWithoutTheType() {
        User user = new User("guest", "guest@example.test");
        Profile qcmOnly = new Profile("DATA_SCIENCE", "Data Science", null);
        ReflectionTestUtils.setField(qcmOnly, "id", 9L);
        qcmOnly.getAllowedTypes().add(ChallengeType.SITUATIONAL_QCM);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(9L)).thenReturn(Optional.of(qcmOnly));

        ApiException exception = assertThrows(ApiException.class,
                () -> simulationService.startSimulation(new StartSimulationRequest(
                        ChallengeType.ARCHITECTURE, DifficultyLevel.INTERMEDIATE, 9L,
                        Set.of(), Set.of(), null, false)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("Data Science"));
        verify(interviewScenarioRepository, never())
                .findByModeAndActiveTrue(any(ChallengeType.class));
    }

    @Test
    void startArchitectureSimulationWithoutScenarioFailsUnprocessable() {
        User user = new User("guest", "guest@example.test");
        Profile ai = new Profile("AI_ENGINEER", "AI Engineer", null);
        ReflectionTestUtils.setField(ai, "id", 9L);
        ai.getAllowedTypes().add(ChallengeType.ARCHITECTURE);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(9L)).thenReturn(Optional.of(ai));
        when(interviewScenarioRepository.findByModeAndActiveTrue(ChallengeType.ARCHITECTURE))
                .thenReturn(List.of());

        ApiException exception = assertThrows(ApiException.class,
                () -> simulationService.startSimulation(new StartSimulationRequest(
                        ChallengeType.ARCHITECTURE, DifficultyLevel.INTERMEDIATE, 9L,
                        Set.of(), Set.of(), null, false)));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatus());
        assertTrue(exception.getMessage().contains("Aucun scénario Architecture"));
        verify(simulationRepository, never()).save(any(Simulation.class));
    }

    @Test
    void startPlacementSimulationDrawsSixOrderedChallenges() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubPlacementPool(List.of(
            placementChallenge(101L, "Java junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(102L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(103L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Java"),
            placementChallenge(104L, "Spring review", ChallengeType.CODE_REVIEW,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(105L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(106L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.ADVANCED, "Java")
        ));
        stubSimulationSave(22L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(List.of(101L, 102L, 103L, 104L, 105L, 106L),
            response.challenges().stream().map(challenge -> challenge.challengeId()).toList());
        Map<Long, DifficultyLevel> difficulties = Map.of(
            101L, DifficultyLevel.JUNIOR,
            102L, DifficultyLevel.JUNIOR,
            103L, DifficultyLevel.INTERMEDIATE,
            104L, DifficultyLevel.INTERMEDIATE,
            105L, DifficultyLevel.INTERMEDIATE,
            106L, DifficultyLevel.ADVANCED);
        assertEquals(List.of(
            DifficultyLevel.JUNIOR,
            DifficultyLevel.JUNIOR,
            DifficultyLevel.INTERMEDIATE,
            DifficultyLevel.INTERMEDIATE,
            DifficultyLevel.INTERMEDIATE,
            DifficultyLevel.ADVANCED),
            response.challenges().stream()
                .map(challenge -> difficulties.get(challenge.challengeId()))
                .toList());
    }

    @Test
    void placementDrawNeverSelectsQuestionsOutsideJavaAndSpringBoot() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubPlacementPool(List.of(
            placementChallenge(101L, "Java junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(102L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(103L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Java"),
            placementChallenge(104L, "Spring review", ChallengeType.CODE_REVIEW,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(105L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(106L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.ADVANCED, "Java"),
            placementChallenge(201L, "SQL junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "SQL / PostgreSQL"),
            placementChallenge(202L, "JPA review", ChallengeType.CODE_REVIEW,
                DifficultyLevel.INTERMEDIATE, "JPA / Hibernate"),
            placementChallenge(203L, "API intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "API / Backend"),
            placementChallenge(204L, "SQL advanced", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.ADVANCED, "SQL / PostgreSQL")
        ));
        stubSimulationSave(26L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(Set.of(101L, 102L, 103L, 104L, 105L, 106L),
            response.challenges().stream()
                .map(challenge -> challenge.challengeId())
                .collect(Collectors.toSet()));
    }

    @Test
    void placementDrawNeverRepeatsAQuestion() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubPlacementPool(List.of(
            placementChallenge(101L, "Java junior one", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(102L, "Java junior two", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(103L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(104L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Java"),
            placementChallenge(105L, "Spring intermediate one", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(106L, "Spring intermediate two", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(107L, "Spring review", ChallengeType.CODE_REVIEW,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(108L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.ADVANCED, "Java")
        ));
        stubSimulationSave(27L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(6, response.challenges().size());
        assertEquals(6, response.challenges().stream()
            .map(challenge -> challenge.challengeId())
            .distinct()
            .count());
    }

    @Test
    void placementDrawSkipsSeenChallenges() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubPlacementPool(List.of(
            placementChallenge(101L, "Java junior seen", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(102L, "Java junior fresh", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(103L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(104L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Java"),
            placementChallenge(105L, "Spring review", ChallengeType.CODE_REVIEW,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(106L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(107L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.ADVANCED, "Java")
        ));
        stubSimulationSave(28L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), Set.of(101L), true));

        List<Long> challengeIds = response.challenges().stream()
            .map(challenge -> challenge.challengeId())
            .toList();
        assertEquals(102L, challengeIds.get(0));
        assertFalse(challengeIds.contains(101L));
    }

    @Test
    void placementDrawPrefersShowcaseQuestionsWhenAtLeastTenAreAvailable() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        List<Challenge> pool = new ArrayList<>();
        List<Long> showcaseIds = new ArrayList<>();
        for (long id = 101L; id <= 110L; id++) {
            pool.add(showcasePlacementChallenge(id, "Java junior vitrine " + id,
                ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, "Java"));
            showcaseIds.add(id);
        }
        pool.add(placementChallenge(111L, "Java junior normale un", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.JUNIOR, "Java"));
        pool.add(placementChallenge(112L, "Java junior normale deux", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.JUNIOR, "Java"));
        pool.add(placementChallenge(201L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.JUNIOR, "Spring Boot"));
        pool.add(placementChallenge(301L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.INTERMEDIATE, "Java"));
        pool.add(placementChallenge(401L, "Spring review", ChallengeType.CODE_REVIEW,
            DifficultyLevel.INTERMEDIATE, "Spring Boot"));
        pool.add(placementChallenge(501L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.INTERMEDIATE, "Spring Boot"));
        pool.add(placementChallenge(601L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.ADVANCED, "Java"));
        stubPlacementPool(pool);
        stubSimulationSave(31L);

        for (int attempt = 0; attempt < 30; attempt++) {
            SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.SITUATIONAL_QCM, null, null,
                Set.of(), Set.of(), null, true));
            assertTrue(showcaseIds.contains(response.challenges().get(0).challengeId()));
        }
    }

    @Test
    void placementDrawUsesAllQuestionsWhenShowcaseCountIsBelowTen() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        List<Challenge> pool = new ArrayList<>();
        for (long id = 101L; id <= 109L; id++) {
            pool.add(showcasePlacementChallenge(id, "Java junior vitrine " + id,
                ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, "Java"));
        }
        for (long id = 110L; id <= 118L; id++) {
            pool.add(placementChallenge(id, "Java junior normale " + id, ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"));
        }
        pool.add(placementChallenge(201L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.JUNIOR, "Spring Boot"));
        pool.add(placementChallenge(301L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.INTERMEDIATE, "Java"));
        pool.add(placementChallenge(401L, "Spring review", ChallengeType.CODE_REVIEW,
            DifficultyLevel.INTERMEDIATE, "Spring Boot"));
        pool.add(placementChallenge(501L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.INTERMEDIATE, "Spring Boot"));
        pool.add(placementChallenge(601L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
            DifficultyLevel.ADVANCED, "Java"));
        stubPlacementPool(pool);
        stubSimulationSave(32L);

        boolean normalQuestionDrawn = false;
        for (int attempt = 0; attempt < 40; attempt++) {
            SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.SITUATIONAL_QCM, null, null,
                Set.of(), Set.of(), null, true));
            long drawnId = response.challenges().get(0).challengeId();
            if (drawnId >= 110L && drawnId <= 118L) {
                normalQuestionDrawn = true;
            }
        }
        assertTrue(normalQuestionDrawn);
    }

    @Test
    void placementDrawFallsBackToOtherCategoryThenToQcm() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubPlacementPool(List.of(
            placementChallenge(102L, "Spring junior one", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(103L, "Spring junior two", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(105L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Java"),
            placementChallenge(107L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(108L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.ADVANCED, "Java")
        ));
        stubSimulationSave(29L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(5, response.challenges().size());
        assertEquals(Set.of(102L, 103L), Set.copyOf(response.challenges().stream()
            .limit(2)
            .map(challenge -> challenge.challengeId())
            .toList()));
        assertEquals(ChallengeType.SITUATIONAL_QCM, response.challenges().get(3).type());
        assertEquals(107L, response.challenges().get(3).challengeId());
    }

    @Test
    void placementPositionWithoutCandidateDoesNotFailStart() {
        User user = new User("guest", "guest@example.test");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubPlacementPool(List.of(
            placementChallenge(101L, "Java junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(102L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(103L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Java"),
            placementChallenge(104L, "Spring review", ChallengeType.CODE_REVIEW,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(105L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot")
        ));
        stubSimulationSave(30L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(5, response.challenges().size());
    }

    @Test
    void placementSimulationIsFlaggedAsPlacement() {
        User user = new User("guest", "guest@example.test");
        Challenge junior = placementChallenge(101L, "Junior",
            ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, "Java");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubPlacementPool(List.of(junior));
        when(simulationRepository.save(any(Simulation.class))).thenAnswer(invocation -> {
            Simulation simulation = invocation.getArgument(0);
            ReflectionTestUtils.setField(simulation, "id", 24L);
            return simulation;
        });
        ArgumentCaptor<Simulation> captor = ArgumentCaptor.forClass(Simulation.class);

        simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        verify(simulationRepository).save(captor.capture());
        assertTrue(captor.getValue().isPlacement());
    }

    @Test
    void configuredSimulationIsNotFlaggedAsPlacement() {
        User user = new User("guest", "guest@example.test");
        Challenge challenge = placementChallenge(201L, "Configured",
            ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR);
        Profile developer = stubDefaultProfile();
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(challengeRepository.findMatchingChallengeIds(
            eq(ChallengeType.SITUATIONAL_QCM), eq(DifficultyLevel.JUNIOR), eq(developer),
            eq(ContentStatus.VALIDATED), any(), any()))
            .thenReturn(ids(List.of(challenge)));
        when(simulationRepository.save(any(Simulation.class))).thenAnswer(invocation -> {
            Simulation simulation = invocation.getArgument(0);
            ReflectionTestUtils.setField(simulation, "id", 25L);
            return simulation;
        });
        ArgumentCaptor<Simulation> captor = ArgumentCaptor.forClass(Simulation.class);

        simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, null,
            Set.of(), Set.of(), null, false));

        verify(simulationRepository).save(captor.capture());
        assertFalse(captor.getValue().isPlacement());
    }

    @Test
    void startSimulationRejectsModeNotAllowedForProfile() {
        User user = new User("guest", "guest@example.test");
        Profile tester = new Profile("TEST", "Test", null);
        ReflectionTestUtils.setField(tester, "id", 9L);
        tester.getAllowedTypes().add(ChallengeType.SITUATIONAL_QCM);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(9L)).thenReturn(Optional.of(tester));

        ApiException exception = assertThrows(ApiException.class,
            () -> simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.CODE_REVIEW, DifficultyLevel.JUNIOR, 9L,
                Set.of(), Set.of(), null, false)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertTrue(exception.getMessage().contains("Test"));
        verify(challengeRepository, never()).findMatchingChallengeIds(
            any(), any(), any(), any(), any(), any());
    }

    @Test
    void startSimulationRejectsInactiveProfile() {
        User user = new User("guest", "guest@example.test");
        Profile data = new Profile("DATA", "Data", null);
        ReflectionTestUtils.setField(data, "id", 9L);
        data.setActive(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(9L)).thenReturn(Optional.of(data));

        ApiException exception = assertThrows(ApiException.class,
            () -> simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, 9L,
                Set.of(), Set.of(), null, false)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Le profil Data n'est pas disponible.", exception.getMessage());
        verify(challengeRepository, never()).findMatchingChallengeIds(
            any(), any(), any(), any(), any(), any());
    }

    @Test
    void placementRejectsInactiveProfile() {
        User user = new User("guest", "guest@example.test");
        Profile data = new Profile("DATA", "Data", null);
        ReflectionTestUtils.setField(data, "id", 9L);
        data.setActive(false);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findById(9L)).thenReturn(Optional.of(data));

        ApiException exception = assertThrows(ApiException.class,
            () -> simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.SITUATIONAL_QCM, null, 9L,
                Set.of(), Set.of(), null, true)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Le profil Data n'est pas disponible.", exception.getMessage());
        verify(profilePlacementPositionRepository, never())
            .findByIdProfileIdOrderByIdDisplayOrderAsc(any());
        verify(simulationRepository, never()).save(any(Simulation.class));
    }

    @Test
    void placementIgnoresAllowedTypesRestriction() {
        User user = new User("guest", "guest@example.test");
        Profile developer = new Profile("DEVELOPER", "Développeur", null);
        ReflectionTestUtils.setField(developer, "id", 1L);
        developer.getAllowedTypes().add(ChallengeType.SITUATIONAL_QCM);
        Challenge review = placementChallenge(104L, "Spring review",
            ChallengeType.CODE_REVIEW, DifficultyLevel.INTERMEDIATE, "Spring Boot");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(profileRepository.findByCode("DEVELOPER")).thenReturn(Optional.of(developer));
        stubPositions(developer, List.of(placementPosition(1,
            DifficultyLevel.INTERMEDIATE, ChallengeType.CODE_REVIEW, "Spring Boot")));
        when(challengeRepository.findPlacementCandidateIds(
            developer, ChallengeType.CODE_REVIEW, DifficultyLevel.INTERMEDIATE,
            Set.of("Spring Boot"))).thenReturn(rows(List.of(review)));
        stubSimulationSave(46L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(List.of(104L), response.challenges().stream()
            .map(challenge -> challenge.challengeId()).toList());
    }

    @Test
    void simulationWithoutProfileIdUsesDeveloperProfile() {
        User user = new User("guest", "guest@example.test");
        Profile developer = stubDefaultProfile();
        Challenge challenge = placementChallenge(201L, "Configured",
            ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(challengeRepository.findMatchingChallengeIds(
            eq(ChallengeType.SITUATIONAL_QCM), eq(DifficultyLevel.JUNIOR), eq(developer),
            eq(ContentStatus.VALIDATED), any(), any()))
            .thenReturn(ids(List.of(challenge)));
        stubSimulationSave(45L);
        ArgumentCaptor<Simulation> captor = ArgumentCaptor.forClass(Simulation.class);

        simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, null,
            Set.of(), Set.of(), null, false));

        verify(simulationRepository).save(captor.capture());
        assertSame(developer, captor.getValue().getProfile());
    }

    @Test
    void placementUsesStoredPositionsInDisplayOrder() {
        User user = new User("guest", "guest@example.test");
        Profile developer = stubDefaultProfile();
        stubPositions(developer, List.of(
            placementPosition(1, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Java"),
            placementPosition(2, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Spring Boot"),
            placementPosition(3, DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, "Java"),
            placementPosition(4, DifficultyLevel.INTERMEDIATE, ChallengeType.CODE_REVIEW, "Spring Boot"),
            placementPosition(5, DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM,
                "Java,Spring Boot"),
            placementPosition(6, DifficultyLevel.ADVANCED, ChallengeType.SITUATIONAL_QCM,
                "Java,Spring Boot")));
        List<Challenge> pool = List.of(
            placementChallenge(101L, "Java junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Java"),
            placementChallenge(102L, "Spring junior", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR, "Spring Boot"),
            placementChallenge(103L, "Java intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Java"),
            placementChallenge(104L, "Spring review", ChallengeType.CODE_REVIEW,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(105L, "Spring intermediate", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.INTERMEDIATE, "Spring Boot"),
            placementChallenge(106L, "Java advanced", ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.ADVANCED, "Java"));
        List<String> requested = new ArrayList<>();
        when(challengeRepository.findPlacementCandidateIds(
            any(Profile.class), any(ChallengeType.class), any(DifficultyLevel.class), anyCollection()))
            .thenAnswer(invocation -> {
                assertSame(developer, invocation.getArgument(0));
                ChallengeType type = invocation.getArgument(1);
                DifficultyLevel difficulty = invocation.getArgument(2);
                Collection<String> categories = invocation.getArgument(3);
                requested.add(difficulty.name() + "/" + type.name() + "/" + String.join(",", categories));
                return rows(pool.stream()
                    .filter(challenge -> challenge.getType() == type)
                    .filter(challenge -> challenge.getDifficulty() == difficulty)
                    .filter(challenge -> challenge.getCategories().stream()
                        .anyMatch(category -> categories.contains(category.getName())))
                    .toList());
            });
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubSimulationSave(46L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(List.of(
            "JUNIOR/SITUATIONAL_QCM/Java",
            "JUNIOR/SITUATIONAL_QCM/Spring Boot",
            "INTERMEDIATE/SITUATIONAL_QCM/Java",
            "INTERMEDIATE/CODE_REVIEW/Spring Boot",
            "INTERMEDIATE/SITUATIONAL_QCM/Java,Spring Boot",
            "ADVANCED/SITUATIONAL_QCM/Java,Spring Boot"), requested);
        assertEquals(List.of(101L, 102L, 103L, 104L, 105L, 106L),
            response.challenges().stream().map(challenge -> challenge.challengeId()).toList());
    }

    @Test
    void placementWithoutStoredPositionsFailsExplicitly() {
        User user = new User("guest", "guest@example.test");
        Profile developer = stubDefaultProfile();
        stubPositions(developer, List.of());
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));

        ApiException exception = assertThrows(ApiException.class, () ->
            simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.SITUATIONAL_QCM, null, null,
                Set.of(), Set.of(), null, true)));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatus());
        assertTrue(exception.getMessage().contains("Aucune position de placement"));
        verify(simulationRepository, never()).save(any(Simulation.class));
    }

    @Test
    void placementFallbackUsesTheResolvedProfile() {
        User user = new User("guest", "guest@example.test");
        Profile developer = stubDefaultProfile();
        stubPositions(developer, List.of(
            placementPosition(1, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Java"),
            placementPosition(2, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Spring Boot")));
        Challenge fallback = placementChallenge(301L, "Spring junior",
            ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, "Spring Boot");
        List<Profile> profiles = new ArrayList<>();
        when(challengeRepository.findPlacementCandidateIds(
            any(Profile.class), any(ChallengeType.class), any(DifficultyLevel.class), anyCollection()))
            .thenAnswer(invocation -> {
                profiles.add(invocation.getArgument(0));
                Collection<String> categories = invocation.getArgument(3);
                return rows(fallback.getCategories().stream()
                    .anyMatch(category -> categories.contains(category.getName()))
                    ? List.of(fallback)
                    : List.of());
            });
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        stubSimulationSave(47L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
            ChallengeType.SITUATIONAL_QCM, null, null,
            Set.of(), Set.of(), null, true));

        assertEquals(1, response.challenges().size());
        assertTrue(profiles.size() > 1);
        assertTrue(profiles.stream().allMatch(profile -> profile == developer));
    }

    @Test
    void startArchitectureSimulationExposesTheScenarioDescription() {
        User user = new User("guest", "guest@example.test");
        Profile developer = stubDefaultProfile();
        InterviewScenario scenario = scenario(12L, "Incident de production");
        scenario.setDescription("Un déploiement a cassé le service. L'équipe doit stabiliser avant d'analyser.");
        List<Challenge> steps = List.of(
                challenge(scenario, 1, "Qualifier"),
                challenge(scenario, 2, "Contenir"),
                challenge(scenario, 3, "Corriger"),
                challenge(scenario, 4, "Vérifier"),
                challenge(scenario, 5, "Capitaliser"));
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(interviewScenarioRepository.findByModeAndActiveTrue(ChallengeType.ARCHITECTURE))
                .thenReturn(List.of(scenario));
        when(challengeRepository.findScenarioChallenges(
                eq(ChallengeType.ARCHITECTURE), eq(DifficultyLevel.INTERMEDIATE), eq(developer),
                eq(ContentStatus.VALIDATED), eq(scenario))).thenReturn(steps);
        stubSimulationSave(52L);

        SimulationResponse response = simulationService.startSimulation(new StartSimulationRequest(
                ChallengeType.ARCHITECTURE, DifficultyLevel.INTERMEDIATE, null,
                Set.of(), Set.of(), null, null));

        assertEquals("Incident de production", response.challenges().get(0).scenarioTitle());
        assertEquals("Un déploiement a cassé le service. L'équipe doit stabiliser avant d'analyser.",
                response.challenges().get(0).scenarioDescription());
    }

    private InterviewScenario scenario(Long id, String title) {
        InterviewScenario scenario = new InterviewScenario();
        ReflectionTestUtils.setField(scenario, "id", id);
        scenario.setTitle(title);
        scenario.setMode(ChallengeType.ARCHITECTURE);
        scenario.setActive(true);
        return scenario;
    }

    private Challenge challenge(InterviewScenario scenario, int order, String title) {
        Challenge challenge = new Challenge();
        challenge.setTitle(title);
        challenge.setType(ChallengeType.ARCHITECTURE);
        challenge.setDifficulty(DifficultyLevel.INTERMEDIATE);
        challenge.setQuestion(title + " question?");
        challenge.setScenario(scenario);
        challenge.setStepOrder(order);
        challenge.setStatus(ContentStatus.VALIDATED);
        return challenge;
    }

    private final java.util.Map<Long, Challenge> knownChallenges = new java.util.HashMap<>();

    @org.junit.jupiter.api.BeforeEach
    void stubChallengeLoading() {
        lenient().when(challengeRepository.findById(any())).thenAnswer(invocation ->
            Optional.ofNullable(knownChallenges.get(invocation.<Long>getArgument(0))));
        lenient().when(challengeRepository.findAllById(any())).thenAnswer(invocation -> {
            List<Challenge> found = new ArrayList<>();
            invocation.<Iterable<Long>>getArgument(0).forEach(id -> {
                if (knownChallenges.containsKey(id)) {
                    found.add(knownChallenges.get(id));
                }
            });
            return found;
        });
    }

    private List<Long> ids(List<Challenge> challenges) {
        challenges.forEach(challenge -> knownChallenges.put(challenge.getId(), challenge));
        return challenges.stream().map(Challenge::getId).toList();
    }

    private List<Object[]> rows(List<Challenge> challenges) {
        challenges.forEach(challenge -> knownChallenges.put(challenge.getId(), challenge));
        return challenges.stream()
            .map(challenge -> new Object[] {challenge.getId(), challenge.isShowcase()})
            .toList();
    }

    private Challenge placementChallenge(
            Long id, String title, ChallengeType type, DifficultyLevel difficulty,
            String... categories) {
        Challenge challenge = new Challenge();
        ReflectionTestUtils.setField(challenge, "id", id);
        challenge.setTitle(title);
        challenge.setType(type);
        challenge.setDifficulty(difficulty);
        challenge.setQuestion(title);
        challenge.setStatus(ContentStatus.VALIDATED);
        challenge.setActive(true);
        for (String category : categories) {
            challenge.getCategories().add(new Category(category, null));
        }
        return challenge;
    }

    private Challenge showcasePlacementChallenge(
            Long id, String title, ChallengeType type, DifficultyLevel difficulty,
            String... categories) {
        Challenge challenge = placementChallenge(id, title, type, difficulty, categories);
        challenge.setShowcase(true);
        return challenge;
    }

    private void stubPlacementPool(List<Challenge> pool) {
        stubPositions(stubDefaultProfile(), developerPositions());
        when(challengeRepository.findPlacementCandidateIds(
            any(Profile.class), any(ChallengeType.class), any(DifficultyLevel.class), anyCollection()))
            .thenAnswer(invocation -> {
                ChallengeType type = invocation.getArgument(1);
                DifficultyLevel difficulty = invocation.getArgument(2);
                Collection<String> categories = invocation.getArgument(3);
                return rows(pool.stream()
                    .filter(challenge -> challenge.getType() == type)
                    .filter(challenge -> challenge.getDifficulty() == difficulty)
                    .filter(challenge -> challenge.getCategories().stream()
                        .anyMatch(category -> categories.contains(category.getName())))
                    .toList());
            });
    }

    private Profile stubDefaultProfile() {
        Profile profile = new Profile("DEVELOPER", "Développeur", null);
        ReflectionTestUtils.setField(profile, "id", 1L);
        when(profileRepository.findByCode("DEVELOPER")).thenReturn(Optional.of(profile));
        return profile;
    }

    private void stubPositions(Profile profile, List<ProfilePlacementPosition> positions) {
        when(profilePlacementPositionRepository
            .findByIdProfileIdOrderByIdDisplayOrderAsc(profile.getId()))
            .thenReturn(positions);
    }

    private List<ProfilePlacementPosition> developerPositions() {
        return List.of(
            placementPosition(1, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Java"),
            placementPosition(2, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Spring Boot"),
            placementPosition(3, DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM, "Java"),
            placementPosition(4, DifficultyLevel.INTERMEDIATE, ChallengeType.CODE_REVIEW, "Spring Boot"),
            placementPosition(5, DifficultyLevel.INTERMEDIATE, ChallengeType.SITUATIONAL_QCM,
                "Java,Spring Boot"),
            placementPosition(6, DifficultyLevel.ADVANCED, ChallengeType.SITUATIONAL_QCM,
                "Java,Spring Boot"));
    }

    private ProfilePlacementPosition placementPosition(
            int displayOrder, DifficultyLevel difficulty, ChallengeType type, String categories) {
        return new ProfilePlacementPosition(
            new ProfilePlacementPositionId(1L, displayOrder), difficulty, type, categories);
    }

    private void stubSimulationSave(Long id) {
        when(simulationRepository.save(any(Simulation.class))).thenAnswer(invocation -> {
            Simulation simulation = invocation.getArgument(0);
            ReflectionTestUtils.setField(simulation, "id", id);
            return simulation;
        });
    }
}
