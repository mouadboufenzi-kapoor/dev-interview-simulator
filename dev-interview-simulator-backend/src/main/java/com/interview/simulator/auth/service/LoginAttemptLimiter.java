package com.interview.simulator.auth.service;

import com.interview.simulator.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LoginAttemptLimiter {

    static final String RATE_LIMIT_MESSAGE = "Trop de tentatives. Réessaie dans quelques minutes.";
    static final int MAX_TRACKED_CLIENTS = 10_000;

    private final int maxFailures;
    private final long failureWindowMs;
    private final long blockMs;
    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();

    public LoginAttemptLimiter(
            @Value("${app.auth.rate-limit.account-max-failures:5}") int maxFailures,
            @Value("${app.auth.rate-limit.account-failure-window:PT15M}") Duration failureWindow,
            @Value("${app.auth.rate-limit.account-block:PT15M}") Duration block) {
        this.maxFailures = maxFailures;
        this.failureWindowMs = failureWindow.toMillis();
        this.blockMs = block.toMillis();
    }

    public void checkAllowed(String identifier) {
        checkAllowed(identifier, System.currentTimeMillis());
    }

    void checkAllowed(String identifier, long now) {
        State state = states.get(key(identifier));
        if (state != null && state.blockedUntil() > now) {
            long remainingMs = state.blockedUntil() - now;
            throw new RateLimitExceededException(secondsCeil(remainingMs), RATE_LIMIT_MESSAGE);
        }
    }

    public void recordFailure(String identifier) {
        recordFailure(identifier, System.currentTimeMillis());
    }

    void recordFailure(String identifier, long now) {
        states.compute(key(identifier), (hash, current) -> {
            boolean expired = current == null || now - current.windowStart() >= failureWindowMs;
            long windowStart = expired ? now : current.windowStart();
            int failures = (expired ? 0 : current.failures()) + 1;
            long blockedUntil = failures >= maxFailures
                    ? now + blockMs
                    : (current == null ? 0L : current.blockedUntil());
            return new State(windowStart, failures, blockedUntil);
        });
        if (states.size() > MAX_TRACKED_CLIENTS) {
            states.entrySet().removeIf(entry ->
                    entry.getValue().blockedUntil() <= now
                            && now - entry.getValue().windowStart() >= failureWindowMs);
        }
    }

    public void reset(String identifier) {
        states.remove(key(identifier));
    }

    int trackedClients() {
        return states.size();
    }

    private String key(String identifier) {
        String normalized = identifier == null ? "" : identifier.trim().toLowerCase(Locale.ROOT);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 indisponible.", exception);
        }
    }

    private long secondsCeil(long millis) {
        return Math.max(1L, (millis + 999L) / 1000L);
    }

    private record State(long windowStart, int failures, long blockedUntil) {
    }
}
