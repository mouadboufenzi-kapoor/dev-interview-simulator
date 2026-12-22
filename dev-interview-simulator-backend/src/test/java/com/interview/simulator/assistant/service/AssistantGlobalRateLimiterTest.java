package com.interview.simulator.assistant.service;

import com.interview.simulator.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssistantGlobalRateLimiterTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final long MINUTE_MS = 60_000L;
    private static final long DAY_MS = 86_400_000L;

    @Test
    void minuteCapRejectsWithPauseMessageAndRetryAfter() {
        AssistantGlobalRateLimiter limiter = new AssistantGlobalRateLimiter(2, 100);
        limiter.check(NOW);
        limiter.check(NOW);

        RateLimitExceededException exception =
                assertThrows(RateLimitExceededException.class, () -> limiter.check(NOW));

        assertEquals(AssistantGlobalRateLimiter.GLOBAL_LIMIT_MESSAGE, exception.getMessage());
        assertEquals(60L, exception.getRetryAfterSeconds());
    }

    @Test
    void minuteWindowResetsAfterMinute() {
        AssistantGlobalRateLimiter limiter = new AssistantGlobalRateLimiter(2, 100);
        assertTrue(limiter.allow(NOW).allowed());
        assertTrue(limiter.allow(NOW).allowed());
        assertFalse(limiter.allow(NOW).allowed());

        assertTrue(limiter.allow(NOW + MINUTE_MS).allowed());
    }

    @Test
    void dayCapRejectsEvenAfterMinuteReset() {
        AssistantGlobalRateLimiter limiter = new AssistantGlobalRateLimiter(10, 3);
        assertTrue(limiter.allow(NOW).allowed());
        assertTrue(limiter.allow(NOW + MINUTE_MS).allowed());
        assertTrue(limiter.allow(NOW + 2 * MINUTE_MS).allowed());

        AssistantGlobalRateLimiter.Decision decision = limiter.allow(NOW + 3 * MINUTE_MS);

        assertFalse(decision.allowed());
        assertEquals(DAY_MS - 3 * MINUTE_MS, decision.retryAfterSeconds() * 1000);
    }

    @Test
    void dayWindowResetsAfterDay() {
        AssistantGlobalRateLimiter limiter = new AssistantGlobalRateLimiter(10, 1);
        assertTrue(limiter.allow(NOW).allowed());
        assertFalse(limiter.allow(NOW + MINUTE_MS).allowed());

        assertTrue(limiter.allow(NOW + DAY_MS).allowed());
    }
}
