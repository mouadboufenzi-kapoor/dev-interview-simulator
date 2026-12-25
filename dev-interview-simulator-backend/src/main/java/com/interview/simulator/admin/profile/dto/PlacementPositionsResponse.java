package com.interview.simulator.admin.profile.dto;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;

import java.util.List;

public record PlacementPositionsResponse(
        Long profileId,
        boolean available,
        int positionCount,
        List<Position> positions,
        List<String> warnings
) {

    public record Position(
            int displayOrder,
            DifficultyLevel difficulty,
            ChallengeType challengeType,
            List<CategoryCount> categories,
            long showcaseCount
    ) {}

    public record CategoryCount(
            String name,
            long count,
            long required,
            boolean missing
    ) {}
}
