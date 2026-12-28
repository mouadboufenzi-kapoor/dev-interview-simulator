package com.interview.simulator.admin.assistant.dto;

import java.time.LocalDateTime;

public record AssistantMessageSample(LocalDateTime askedAt, boolean debrief, String question, String reply) {
}
