package com.interview.simulator.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AssistantChatRequest(
        @NotBlank(message = "Le message est obligatoire.") String message,
        @Pattern(
                regexp = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
                message = "L'identifiant de conversation est invalide.")
        String conversationId) {
}
