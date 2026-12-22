package com.interview.simulator.admin.assistant.dto;

public record AssistantDailyStats(
        String date,
        long messages,
        long conversations,
        long opens) {
}
