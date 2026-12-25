package com.interview.simulator.assistant.usage;

public enum AssistantUsageOutcome {
    ANSWERED,
    GUARD_CODE,
    GUARD_LANGUAGE,
    RATE_LIMITED_IP,
    RATE_LIMITED_GLOBAL,
    BUSY,
    UNAVAILABLE,
    INVALID,
    CANCELLED,
    DEBRIEF_ANSWERED,
    DEBRIEF_FALLBACK,
    DEBRIEF_CACHED,
    DEBRIEF_TOO_FEW,
    DEBRIEF_CANCELLED
}
