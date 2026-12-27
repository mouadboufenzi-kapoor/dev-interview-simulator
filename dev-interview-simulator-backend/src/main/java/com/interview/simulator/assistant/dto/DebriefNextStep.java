package com.interview.simulator.assistant.dto;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;

import java.util.Set;

public record DebriefNextStep(String kind, String label, NextSimulation simulation) {

    public static final String KIND_PLACEMENT_CONTINUE = "PLACEMENT_CONTINUE";
    public static final String KIND_TARGETED = "TARGETED";
    public static final String KIND_REPEAT = "REPEAT";
    public static final String KIND_LEVEL_UP = "LEVEL_UP";
    public static final String KIND_CONFIRM = "CONFIRM";
    public static final String KIND_SUGGESTED = "SUGGESTED";
    public static final String KIND_PLACEMENT = "PLACEMENT";

    public record NextSimulation(
            ChallengeType mode,
            DifficultyLevel difficulty,
            Long profileId,
            Set<Long> categoryIds,
            Set<Long> skillIds,
            Set<Long> excludeChallengeIds) {
    }
}
