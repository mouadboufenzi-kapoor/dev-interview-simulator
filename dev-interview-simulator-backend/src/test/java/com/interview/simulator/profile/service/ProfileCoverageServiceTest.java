package com.interview.simulator.profile.service;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfileCoverageServiceTest {

    @Mock private ChallengeRepository challengeRepository;

    private final Profile profile = profile();

    @Test
    void sumsEveryAllowedTypeAndArchitectureScenarios() {
        when(challengeRepository.countCoverageByCategory(
                profile.getId(), DifficultyLevel.JUNIOR, null, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(
                        row(ChallengeType.SITUATIONAL_QCM, "Docker", 12L),
                        row(ChallengeType.PROBLEM_SOLVING, "Docker", 5L)));
        when(challengeRepository.countArchitectureCoverageByCategory(
                profile.getId(), DifficultyLevel.JUNIOR, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(row(ChallengeType.ARCHITECTURE, "Docker", 3L)));

        Map<String, Long> counts = service().countByCategory(profile, DifficultyLevel.JUNIOR);

        assertEquals(20L, counts.get("Docker"));
        verify(challengeRepository).countCoverageByCategory(
                profile.getId(), DifficultyLevel.JUNIOR, null, ContentStatus.VALIDATED);
    }

    @Test
    void sameCountAppliesThePositionType() {
        when(challengeRepository.countCoverageByCategory(
                profile.getId(), DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(
                        row(ChallengeType.SITUATIONAL_QCM, "Docker", 7L),
                        row(ChallengeType.SITUATIONAL_QCM, "Cloud", 4L)));

        long count = service().countByCategoryAndType(
                profile, DifficultyLevel.JUNIOR, ChallengeType.SITUATIONAL_QCM, "Docker");

        assertEquals(7L, count);
    }

    @Test
    void sameCountOfArchitecturePositionCountsScenarios() {
        when(challengeRepository.countArchitectureCoverageByCategory(
                profile.getId(), DifficultyLevel.ADVANCED, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of(row(ChallengeType.ARCHITECTURE, "Cloud", 2L)));

        long count = service().countByCategoryAndType(
                profile, DifficultyLevel.ADVANCED, ChallengeType.ARCHITECTURE, "Cloud");

        assertEquals(2L, count);
    }

    @Test
    void categoryWithoutQuestionCountsZero() {
        when(challengeRepository.countCoverageByCategory(
                profile.getId(), DifficultyLevel.ADVANCED, null, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of());
        when(challengeRepository.countArchitectureCoverageByCategory(
                profile.getId(), DifficultyLevel.ADVANCED, ContentStatus.VALIDATED))
                .thenReturn(List.<Object[]>of());

        Map<String, Long> counts = service().countByCategory(profile, DifficultyLevel.ADVANCED);

        assertEquals(0L, counts.getOrDefault("Kubernetes", 0L));
    }

    private ProfileCoverageService service() {
        return new ProfileCoverageService(challengeRepository);
    }

    private Object[] row(ChallengeType type, String category, long count) {
        return new Object[]{profile.getId(), profile.getName(),
                DifficultyLevel.JUNIOR, type, 10L, category, count};
    }

    private Profile profile() {
        Profile profile = new Profile("DEVOPS_CLOUD", "DevOps & Cloud", "Infrastructure.");
        org.springframework.test.util.ReflectionTestUtils.setField(profile, "id", 10L);
        return profile;
    }
}
