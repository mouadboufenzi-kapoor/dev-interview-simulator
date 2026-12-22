package com.interview.simulator.admin.assistant.dto;

import java.util.List;
import java.util.Map;

public record AssistantStatsResponse(
        long opens,
        long uniqueVisitors,
        long messages,
        long conversations,
        Double messagesPerConversation,
        Double openToMessageRate,
        long quickReplyClicks,
        long introTalkClicks,
        Map<String, Long> outcomes,
        Map<String, Long> chatSteps,
        Double fallbackRate,
        Double latencyMedianMs,
        Double latencyP95Ms,
        Double authenticatedShare,
        List<AssistantDailyStats> daily) {
}
