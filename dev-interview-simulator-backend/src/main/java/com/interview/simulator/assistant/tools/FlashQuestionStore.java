package com.interview.simulator.assistant.tools;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class FlashQuestionStore {

    static final Duration TTL = Duration.ofMinutes(30);
    static final int MAX_ENTRIES = 5_000;

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final Clock clock;

    public FlashQuestionStore() {
        this(Clock.systemUTC());
    }

    FlashQuestionStore(Clock clock) {
        this.clock = clock;
    }

    public void put(String conversationId, Long challengeId, String sessionId) {
        put(conversationId, challengeId, sessionId, List.of());
    }

    public void put(String conversationId, Long challengeId, String sessionId, List<Integer> order) {
        Instant now = clock.instant();
        if (pending.size() >= MAX_ENTRIES) {
            pending.values().removeIf(entry -> entry.expiresAt().isBefore(now));
        }
        if (pending.size() < MAX_ENTRIES || pending.containsKey(conversationId)) {
            pending.put(conversationId, new Pending(challengeId, sessionId, now.plus(TTL), List.copyOf(order)));
        }
    }

    public Optional<Pending> find(String conversationId) {
        Pending entry = pending.get(conversationId);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt().isBefore(clock.instant())) {
            pending.remove(conversationId, entry);
            return Optional.empty();
        }
        return Optional.of(entry);
    }

    public void remove(String conversationId) {
        pending.remove(conversationId);
    }

    public record Pending(Long challengeId, String sessionId, Instant expiresAt, List<Integer> order) {
    }
}
