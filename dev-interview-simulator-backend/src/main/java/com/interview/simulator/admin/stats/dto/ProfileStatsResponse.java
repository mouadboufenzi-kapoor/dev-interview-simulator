package com.interview.simulator.admin.stats.dto;

public record ProfileStatsResponse(
        Long profileId,
        String profileCode,
        String profileName,
        long totalChallenges,
        long challengesDraft,
        long challengesValidated,
        long challengesArchived,
        long totalSimulations,
        long completedSimulations,
        long inProgressSimulations,
        long abandonedSimulations,
        long placementSimulations
) {}
