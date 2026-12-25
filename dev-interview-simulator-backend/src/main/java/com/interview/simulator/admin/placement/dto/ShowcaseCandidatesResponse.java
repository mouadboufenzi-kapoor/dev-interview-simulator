package com.interview.simulator.admin.placement.dto;

import com.interview.simulator.admin.challenge.validation.ChallengeLengthRules;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;

import java.util.List;

public record ShowcaseCandidatesResponse(
        Long profileId,
        int displayOrder,
        DifficultyLevel difficulty,
        ChallengeType challengeType,
        ChallengeLengthRules.Limits limits,
        List<Candidate> candidates
) {

    public record Candidate(
            Long id,
            DifficultyLevel difficulty,
            String context,
            String question,
            String explanation,
            List<Option> options
    ) {
    }

    public record Option(
            int displayOrder,
            String content,
            boolean correct
    ) {
    }
}
