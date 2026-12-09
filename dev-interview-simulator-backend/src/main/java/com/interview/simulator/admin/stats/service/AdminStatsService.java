package com.interview.simulator.admin.stats.service;

import com.interview.simulator.admin.stats.dto.AdminStatsResponse;
import com.interview.simulator.admin.stats.dto.ProfileStatsResponse;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.challenge.repository.InterviewScenarioRepository;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.entity.SimulationStatus;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.repository.UserRepository;
import com.interview.simulator.user.service.UserResolver;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminStatsService {

    private static final int NEW_USERS_WINDOW_DAYS = 7;
    private static final int NEW_USERS_LONG_WINDOW_DAYS = 30;

    private final ChallengeRepository challengeRepository;
    private final ProfileRepository profileRepository;
    private final InterviewScenarioRepository interviewScenarioRepository;
    private final SimulationRepository simulationRepository;
    private final UserRepository userRepository;

    public AdminStatsService(
            ChallengeRepository challengeRepository,
            ProfileRepository profileRepository,
            InterviewScenarioRepository interviewScenarioRepository,
            SimulationRepository simulationRepository,
            UserRepository userRepository) {
        this.challengeRepository = challengeRepository;
        this.profileRepository = profileRepository;
        this.interviewScenarioRepository = interviewScenarioRepository;
        this.simulationRepository = simulationRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public AdminStatsResponse getStats() {
        Map<String, Long> byType = new LinkedHashMap<>();
        for (ChallengeType type : ChallengeType.values()) {
            byType.put(type.name(), challengeRepository.countByType(type));
        }

        long totalSimulations = simulationRepository.count();
        long completedSimulations = simulationRepository.countByStatus(SimulationStatus.COMPLETED);
        long inProgressSimulations = simulationRepository.countByStatus(SimulationStatus.IN_PROGRESS);
        long abandonedSimulations = simulationRepository.countByStatus(SimulationStatus.ABANDONED);
        long registeredSimulations = simulationRepository.countByUserUsernameNot(UserResolver.GUEST_USERNAME);
        long activeUsers = simulationRepository.countDistinctRegisteredUsersWithSimulations(
                UserResolver.GUEST_USERNAME);
        long placementSimulations = simulationRepository.countByPlacementTrue();
        long placementCompleted =
                simulationRepository.countByPlacementTrueAndStatus(SimulationStatus.COMPLETED);
        long guestPlacementSimulations =
                simulationRepository.countByPlacementTrueAndUserUsername(UserResolver.GUEST_USERNAME);
        LocalDateTime now = LocalDateTime.now();

        return new AdminStatsResponse(
                challengeRepository.count(),
                challengeRepository.countByStatus(ContentStatus.DRAFT),
                challengeRepository.countByStatus(ContentStatus.VALIDATED),
                challengeRepository.countByStatus(ContentStatus.ARCHIVED),
                byType,
                profileRepository.count(),
                profileRepository.countByActiveTrue(),
                interviewScenarioRepository.count(),
                interviewScenarioRepository.countByActiveTrue(),
                totalSimulations,
                completedSimulations,
                inProgressSimulations,
                userRepository.countByUsernameNot(UserResolver.GUEST_USERNAME),
                userRepository.countByUsernameNotAndCreatedAtAfter(
                        UserResolver.GUEST_USERNAME, now.minusDays(NEW_USERS_WINDOW_DAYS)),
                userRepository.countByUsernameNotAndCreatedAtAfter(
                        UserResolver.GUEST_USERNAME, now.minusDays(NEW_USERS_LONG_WINDOW_DAYS)),
                abandonedSimulations,
                percentage(completedSimulations, totalSimulations),
                average(registeredSimulations, activeUsers),
                placementSimulations,
                placementCompleted,
                guestPlacementSimulations,
                buildProfileStats()
        );
    }

    private List<ProfileStatsResponse> buildProfileStats() {
        List<Profile> profiles = profileRepository.findAllByOrderByNameAsc();
        Map<Long, ProfileTotals> totals = new LinkedHashMap<>();
        for (Profile profile : profiles) {
            totals.put(profile.getId(), new ProfileTotals());
        }
        for (Object[] row : challengeRepository.countByProfileAndStatus()) {
            ProfileTotals stats = totals.get(((Number) row[0]).longValue());
            if (stats == null) {
                continue;
            }
            long count = ((Number) row[2]).longValue();
            switch ((ContentStatus) row[1]) {
                case DRAFT -> stats.challengesDraft += count;
                case VALIDATED -> stats.challengesValidated += count;
                case ARCHIVED -> stats.challengesArchived += count;
            }
        }
        for (Object[] row : simulationRepository.countByProfileAndStatus()) {
            ProfileTotals stats = totals.get(((Number) row[0]).longValue());
            if (stats == null) {
                continue;
            }
            long count = ((Number) row[2]).longValue();
            stats.placementSimulations += row[3] == null ? 0L : ((Number) row[3]).longValue();
            switch ((SimulationStatus) row[1]) {
                case COMPLETED -> stats.completedSimulations += count;
                case IN_PROGRESS -> stats.inProgressSimulations += count;
                case ABANDONED -> stats.abandonedSimulations += count;
            }
        }
        return profiles.stream()
                .map(profile -> totals.get(profile.getId()).toResponse(profile))
                .toList();
    }

    private static final class ProfileTotals {

        private long challengesDraft;
        private long challengesValidated;
        private long challengesArchived;
        private long completedSimulations;
        private long inProgressSimulations;
        private long abandonedSimulations;
        private long placementSimulations;

        private ProfileStatsResponse toResponse(Profile profile) {
            return new ProfileStatsResponse(
                    profile.getId(),
                    profile.getCode(),
                    profile.getName(),
                    challengesDraft + challengesValidated + challengesArchived,
                    challengesDraft,
                    challengesValidated,
                    challengesArchived,
                    completedSimulations + inProgressSimulations + abandonedSimulations,
                    completedSimulations,
                    inProgressSimulations,
                    abandonedSimulations,
                    placementSimulations
            );
        }
    }

    private Double percentage(long part, long total) {
        return total == 0 ? null : Math.round(part * 1000.0 / total) / 10.0;
    }

    private Double average(long simulations, long users) {
        return users == 0 ? null : Math.round(simulations * 10.0 / users) / 10.0;
    }
}
