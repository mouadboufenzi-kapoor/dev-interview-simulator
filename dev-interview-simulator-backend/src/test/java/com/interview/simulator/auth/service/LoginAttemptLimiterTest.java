package com.interview.simulator.auth.service;

import com.interview.simulator.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginAttemptLimiterTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final String IDENTIFIER = "test@example.com";
    private static final long WINDOW_MS = Duration.ofMinutes(15).toMillis();

    private final LoginAttemptLimiter limiter =
            new LoginAttemptLimiter(5, Duration.ofMinutes(15), Duration.ofMinutes(15));

    @Test
    void fiveFailuresBlockNextAttemptForFifteenMinutes() {
        for (int index = 0; index < 5; index++) {
            limiter.recordFailure(IDENTIFIER, NOW);
        }

        RateLimitExceededException exception = assertThrows(RateLimitExceededException.class,
                () -> limiter.checkAllowed(IDENTIFIER, NOW));

        assertEquals("Trop de tentatives. Réessaie dans quelques minutes.", exception.getMessage());
        assertEquals(900L, exception.getRetryAfterSeconds());
    }

    @Test
    void blockExpiresAfterFifteenMinutes() {
        for (int index = 0; index < 5; index++) {
            limiter.recordFailure(IDENTIFIER, NOW);
        }

        assertDoesNotThrow(() -> limiter.checkAllowed(IDENTIFIER, NOW + WINDOW_MS));
    }

    @Test
    void failureCountIsNormalizedAndIsolatedPerIdentifier() {
        for (int index = 0; index < 5; index++) {
            limiter.recordFailure("  Test@Example.COM ", NOW);
        }

        assertThrows(RateLimitExceededException.class, () -> limiter.checkAllowed(IDENTIFIER, NOW));
        assertDoesNotThrow(() -> limiter.checkAllowed("other@example.com", NOW));
    }

    @Test
    void successResetClearsTheFailures() {
        for (int index = 0; index < 5; index++) {
            limiter.recordFailure(IDENTIFIER, NOW);
        }
        limiter.reset(IDENTIFIER);

        assertDoesNotThrow(() -> limiter.checkAllowed(IDENTIFIER, NOW));
    }

    @Test
    void failuresOlderThanWindowDoNotAccumulate() {
        for (int index = 0; index < 4; index++) {
            limiter.recordFailure(IDENTIFIER, NOW);
        }
        limiter.recordFailure(IDENTIFIER, NOW + WINDOW_MS);

        assertDoesNotThrow(() -> limiter.checkAllowed(IDENTIFIER, NOW + WINDOW_MS));
    }
}
