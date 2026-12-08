package com.interview.simulator.admin.profile.dto;

import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record PlacementPositionRequest(
        @NotNull(message = "La difficulté est obligatoire.")
        DifficultyLevel difficulty,
        @NotNull(message = "Le type de challenge est obligatoire.")
        ChallengeType challengeType,
        @NotNull(message = "Au moins une catégorie est obligatoire.")
        List<@NotBlank(message = "Une catégorie ne peut pas être vide.") String> categories
) {}
