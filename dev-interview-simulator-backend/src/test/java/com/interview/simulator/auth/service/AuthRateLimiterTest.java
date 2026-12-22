package com.interview.simulator.auth.service;

import com.interview.simulator.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthRateLimiterTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final long WINDOW_MS = Duration.ofMinutes(1).toMillis();

    private final AuthRateLimiter limiter = new AuthRateLimiter(20, Duration.ofMinutes(1));

    @Test
    void twentyFirstRequestInWindowIsRejected() {
        for (int index = 0; index < 20; index++) {
            assertTrue(limiter.allow("203.0.113.7", NOW).allowed());
        }

        AuthRateLimiter.Decision decision = limiter.allow("203.0.113.7", NOW);

        assertFalse(decision.allowed());
        assertEquals(60L, decision.retryAfterSeconds());
    }

    @Test
    void rejectedCheckThrowsAuthMessage() {
        for (int index = 0; index < 20; index++) {
            limiter.check("203.0.113.7");
        }

        RateLimitExceededException exception =
                assertThrows(RateLimitExceededException.class, () -> limiter.check("203.0.113.7"));

        assertEquals("Trop de tentatives. Réessaie dans quelques minutes.", exception.getMessage());
    }

    @Test
    void anotherClientIsNotAffectedAndWindowResets() {
        for (int index = 0; index < 20; index++) {
            limiter.allow("203.0.113.7", NOW);
        }
        assertFalse(limiter.allow("203.0.113.7", NOW).allowed());
        assertTrue(limiter.allow("198.51.100.9", NOW).allowed());
        assertTrue(limiter.allow("203.0.113.7", NOW + WINDOW_MS).allowed());
    }
}
