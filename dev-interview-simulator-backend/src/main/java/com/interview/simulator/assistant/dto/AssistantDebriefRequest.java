package com.interview.simulator.assistant.dto;

import com.interview.simulator.challenge.entity.DifficultyLevel;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record AssistantDebriefRequest(
        @NotNull(message = "L'identifiant de simulation est obligatoire.")
        @Positive(message = "L'identifiant de simulation est invalide.")
        Long simulationId,
        @Pattern(
                regexp = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
                message = "L'identifiant de conversation est invalide.")
        String conversationId,
        PlacementLevel estimatedLevel,
        DifficultyLevel nextPlacementLevel) {
}
