package com.interview.simulator.assistant.service;

import com.interview.simulator.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AssistantRateLimiter {

    static final int MAX_TRACKED_CLIENTS = 10_000;
    static final String RATE_LIMIT_MESSAGE = "Tu envoies trop de messages. Réessaie dans quelques instants.";

    private final int maxRequests;
    private final long windowMs;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public AssistantRateLimiter(
            @Value("${app.assistant.rate-limit.max-requests:10}") int maxRequests,
            @Value("${app.assistant.rate-limit.window:PT1M}") Duration window) {
        this.maxRequests = maxRequests;
        this.windowMs = window.toMillis();
    }

    public void check(String clientAddress) {
        Decision decision = allow(clientAddress, System.currentTimeMillis());
        if (!decision.allowed()) {
            throw new RateLimitExceededException(decision.retryAfterSeconds(), RATE_LIMIT_MESSAGE);
        }
    }

    Decision allow(String clientAddress, long now) {
        Window window = windows.compute(hash(clientAddress), (key, current) ->
                current == null || now - current.start() >= windowMs
                        ? new Window(now, 1)
                        : new Window(current.start(), current.count() + 1));
        if (windows.size() > MAX_TRACKED_CLIENTS) {
            windows.entrySet().removeIf(entry -> now - entry.getValue().start() >= windowMs);
        }
        if (window.count() <= maxRequests) {
            return new Decision(true, 0L);
        }
        long remainingMs = Math.max(0L, windowMs - (now - window.start()));
        return new Decision(false, Math.max(1L, (remainingMs + 999L) / 1000L));
    }

    int trackedClients() {
        return windows.size();
    }

    private String hash(String clientAddress) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((clientAddress == null ? "unknown" : clientAddress)
                            .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 indisponible.", exception);
        }
    }

    record Decision(boolean allowed, long retryAfterSeconds) {
    }

    private record Window(long start, int count) {
    }
}
