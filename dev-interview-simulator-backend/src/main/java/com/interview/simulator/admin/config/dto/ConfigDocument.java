package com.interview.simulator.admin.config.dto;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;

import java.util.List;
import java.util.Set;

public record ConfigDocument(
        Integer version,
        List<CategoryEntry> categories,
        List<SkillEntry> skills,
        List<ProfileEntry> profiles
) {

    public record CategoryEntry(
            String name,
            String description
    ) {
    }

    public record SkillEntry(
            String name,
            String description
    ) {
    }

    public record ProfileEntry(
            String code,
            String name,
            String description,
            Integer displayOrder,
            Boolean announced,
            String generationGuidelines,
            Set<ChallengeType> allowedTypes,
            List<String> categories,
            List<PositionEntry> positions
    ) {
    }

    public record PositionEntry(
            Integer displayOrder,
            DifficultyLevel difficulty,
            ChallengeType challengeType,
            List<String> categories
    ) {
    }
}
