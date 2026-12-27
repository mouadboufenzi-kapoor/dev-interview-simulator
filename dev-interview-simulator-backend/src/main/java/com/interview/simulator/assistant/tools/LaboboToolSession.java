package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public class LaboboToolSession {

    public static final int MAX_CALLS = 4;
    static final String LIMIT_REACHED = "Limite d'outils atteinte pour ce message. Réponds avec ce que tu as.";
    static final String TOOL_FAILED = "Donnée indisponible pour le moment. Réponds sans elle.";

    private static final Logger log = LoggerFactory.getLogger(LaboboToolSession.class);

    private final Long userId;
    private final String conversationId;
    private final String id = UUID.randomUUID().toString();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<DebriefNextStep> suggestion = new AtomicReference<>();
    private final java.util.Set<String> calledTools = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public LaboboToolSession(Long userId, String conversationId) {
        this.userId = userId;
        this.conversationId = conversationId;
    }

    public Long userId() {
        return userId;
    }

    public String conversationId() {
        return conversationId;
    }

    public String id() {
        return id;
    }

    public void suggest(DebriefNextStep step) {
        suggestion.set(step);
    }

    public Optional<DebriefNextStep> suggestion() {
        return Optional.ofNullable(suggestion.get());
    }

    public boolean called(String tool) {
        return calledTools.contains(tool);
    }

    public int callCount() {
        return calls.get();
    }

    String run(String tool, Supplier<String> action) {
        calledTools.add(tool);
        if (calls.incrementAndGet() > MAX_CALLS) {
            return LIMIT_REACHED;
        }
        try {
            String result = action.get();
            log.info("Labobo outil {} appelé ({} caractères)", tool, result.length());
            return result;
        } catch (RuntimeException exception) {
            log.warn("Labobo outil {} en échec ({})", tool, exception.getClass().getSimpleName());
            return TOOL_FAILED;
        }
    }
}
