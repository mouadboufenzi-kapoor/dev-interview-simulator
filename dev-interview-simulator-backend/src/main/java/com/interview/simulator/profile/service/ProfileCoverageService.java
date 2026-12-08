package com.interview.simulator.profile.service;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ProfileCoverageService {

    private static final ContentStatus COUNTED_STATUS = ContentStatus.VALIDATED;
    private static final int CATEGORY_NAME_INDEX = 5;
    private static final int COUNT_INDEX = 6;

    private final ChallengeRepository challengeRepository;

    public ProfileCoverageService(ChallengeRepository challengeRepository) {
        this.challengeRepository = challengeRepository;
    }

    public Map<String, Long> countByCategory(Profile profile, DifficultyLevel difficulty) {
        Map<String, Long> counts = new HashMap<>();
        accumulate(counts, challengeRepository.countCoverageByCategory(
                profile.getId(), difficulty, null, COUNTED_STATUS));
        accumulate(counts, challengeRepository.countArchitectureCoverageByCategory(
                profile.getId(), difficulty, COUNTED_STATUS));
        return counts;
    }

    public Map<String, Long> countByCategoryIncludingInactive(Profile profile, DifficultyLevel difficulty) {
        Map<String, Long> counts = new HashMap<>();
        accumulate(counts, challengeRepository.countCoverageByCategoryIncludingInactiveProfiles(
                profile.getId(), difficulty, null, COUNTED_STATUS));
        accumulate(counts, challengeRepository.countArchitectureCoverageByCategoryIncludingInactiveProfiles(
                profile.getId(), difficulty, COUNTED_STATUS));
        return counts;
    }

    public long countByCategoryAndType(
            Profile profile, DifficultyLevel difficulty, ChallengeType type, String category) {
        List<Object[]> rows = type == ChallengeType.ARCHITECTURE
                ? challengeRepository.countArchitectureCoverageByCategory(profile.getId(), difficulty, COUNTED_STATUS)
                : challengeRepository.countCoverageByCategory(profile.getId(), difficulty, type, COUNTED_STATUS);
        return rows.stream()
                .filter(row -> category.equals(row[CATEGORY_NAME_INDEX]))
                .mapToLong(row -> ((Number) row[COUNT_INDEX]).longValue())
                .sum();
    }

    private void accumulate(Map<String, Long> counts, List<Object[]> rows) {
        for (Object[] row : rows) {
            counts.merge((String) row[CATEGORY_NAME_INDEX], ((Number) row[COUNT_INDEX]).longValue(), Long::sum);
        }
    }
}
