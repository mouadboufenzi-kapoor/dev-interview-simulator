package com.interview.simulator.assistant.usage;

import java.time.LocalDateTime;

public record AssistantUsageEntry(
        LocalDateTime createdAt,
        boolean newConversation,
        boolean authenticated,
        AssistantUsageOutcome outcome,
        String chatStep,
        int fallbackCount,
        int latencyMs,
        int messageLength) {
}
