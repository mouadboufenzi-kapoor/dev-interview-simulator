package com.interview.simulator.assistant.service;

import com.interview.simulator.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AssistantGlobalRateLimiter {

    static final String GLOBAL_LIMIT_MESSAGE =
            "Labobo fait une petite pause, il a beaucoup discuté aujourd'hui. Reviens un peu plus tard !";

    private static final long MINUTE_MS = 60_000L;
    private static final long DAY_MS = 86_400_000L;

    private final int maxPerMinute;
    private final int maxPerDay;
    private final Object lock = new Object();
    private long minuteStart;
    private int minuteCount;
    private long dayStart;
    private int dayCount;

    public AssistantGlobalRateLimiter(
            @Value("${app.assistant.rate-limit.global-per-minute:60}") int maxPerMinute,
            @Value("${app.assistant.rate-limit.global-per-day:2000}") int maxPerDay) {
        this.maxPerMinute = maxPerMinute;
        this.maxPerDay = maxPerDay;
    }

    public void check() {
        check(System.currentTimeMillis());
    }

    void check(long now) {
        Decision decision = allow(now);
        if (!decision.allowed()) {
            throw new RateLimitExceededException(decision.retryAfterSeconds(), GLOBAL_LIMIT_MESSAGE);
        }
    }

    Decision allow(long now) {
        synchronized (lock) {
            rollWindows(now);
            if (minuteCount >= maxPerMinute) {
                return new Decision(false, secondsCeil(minuteStart + MINUTE_MS - now));
            }
            if (dayCount >= maxPerDay) {
                return new Decision(false, secondsCeil(dayStart + DAY_MS - now));
            }
            minuteCount++;
            dayCount++;
            return new Decision(true, 0L);
        }
    }

    private void rollWindows(long now) {
        if (minuteStart == 0 || now - minuteStart >= MINUTE_MS) {
            minuteStart = now;
            minuteCount = 0;
        }
        if (dayStart == 0 || now - dayStart >= DAY_MS) {
            dayStart = now;
            dayCount = 0;
        }
    }

    private long secondsCeil(long millis) {
        return Math.max(1L, (millis + 999L) / 1000L);
    }

    record Decision(boolean allowed, long retryAfterSeconds) {
    }
}
