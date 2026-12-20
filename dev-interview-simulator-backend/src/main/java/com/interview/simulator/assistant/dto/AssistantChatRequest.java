package com.interview.simulator.assistant.dto;

import jakarta.validation.constraints.NotBlank;

public record AssistantChatRequest(@NotBlank(message = "Le message est obligatoire.") String message) {
}
