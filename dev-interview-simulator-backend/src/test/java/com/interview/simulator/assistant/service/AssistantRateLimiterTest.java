package com.interview.simulator.assistant.service;

import com.interview.simulator.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssistantRateLimiterTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final int MAX_REQUESTS = 10;
    private static final long WINDOW_MS = Duration.ofMinutes(1).toMillis();

    private final AssistantRateLimiter limiter =
            new AssistantRateLimiter(MAX_REQUESTS, Duration.ofMinutes(1));

    @Test
    void eleventhRequestInWindowIsRejected() {
        for (int index = 0; index < MAX_REQUESTS; index++) {
            assertTrue(limiter.allow("203.0.113.7", NOW).allowed());
        }

        AssistantRateLimiter.Decision decision = limiter.allow("203.0.113.7", NOW);

        assertFalse(decision.allowed());
        assertEquals(60L, decision.retryAfterSeconds());
    }

    @Test
    void eleventhCheckThrowsAssistantMessage() {
        for (int index = 0; index < MAX_REQUESTS; index++) {
            limiter.check("203.0.113.7");
        }

        RateLimitExceededException exception =
                assertThrows(RateLimitExceededException.class, () -> limiter.check("203.0.113.7"));

        assertEquals("Tu envoies trop de messages. Réessaie dans quelques instants.", exception.getMessage());
        assertEquals(60L, exception.getRetryAfterSeconds());
    }

    @Test
    void anotherClientIsNotAffected() {
        for (int index = 0; index < MAX_REQUESTS; index++) {
            assertTrue(limiter.allow("203.0.113.7", NOW).allowed());
        }
        assertFalse(limiter.allow("203.0.113.7", NOW).allowed());

        assertTrue(limiter.allow("198.51.100.9", NOW).allowed());
    }

    @Test
    void windowResetsAfterExpiry() {
        for (int index = 0; index < MAX_REQUESTS; index++) {
            limiter.allow("203.0.113.7", NOW);
        }
        assertFalse(limiter.allow("203.0.113.7", NOW).allowed());

        assertTrue(limiter.allow("203.0.113.7", NOW + WINDOW_MS).allowed());
    }
}
