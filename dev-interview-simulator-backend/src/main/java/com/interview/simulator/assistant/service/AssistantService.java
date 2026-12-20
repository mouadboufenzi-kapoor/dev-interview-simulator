package com.interview.simulator.assistant.service;

import com.interview.simulator.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    private static final String UNAVAILABLE_MESSAGE = "L'assistant est momentanément indisponible.";
    private static final String MESSAGE_TOO_LONG_MESSAGE = "Le message dépasse la longueur maximale autorisée.";

    private final ChatClient chatClient;
    private final AssistantReplyGuard replyGuard;
    private final String systemPrompt;
    private final boolean enabled;
    private final int maxMessageLength;

    public AssistantService(
            ChatClient.Builder chatClientBuilder,
            AssistantReplyGuard replyGuard,
            @Value("classpath:prompts/assistant-system.st") Resource systemPromptResource,
            @Value("${app.assistant.enabled:true}") boolean enabled,
            @Value("${app.assistant.max-message-length:500}") int maxMessageLength) {
        this.chatClient = chatClientBuilder.build();
        this.replyGuard = replyGuard;
        this.systemPrompt = loadSystemPrompt(systemPromptResource);
        this.enabled = enabled;
        this.maxMessageLength = maxMessageLength;
    }

    public String reply(String message) {
        if (!enabled) {
            throw unavailable();
        }
        if (message.length() > maxMessageLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, MESSAGE_TOO_LONG_MESSAGE);
        }
        long startNanos = System.nanoTime();
        String rawReply;
        try {
            rawReply = chatClient.prompt()
                    .system(systemPrompt)
                    .user(message)
                    .call()
                    .content();
        } catch (RuntimeException exception) {
            log.warn("Assistant model call failed ({}) after {} ms",
                    exception.getClass().getSimpleName(), elapsedMillis(startNanos));
            throw unavailable();
        }
        String reply = replyGuard.clean(rawReply);
        if (reply.isEmpty()) {
            log.warn("Assistant model returned an empty reply after {} ms", elapsedMillis(startNanos));
            throw unavailable();
        }
        log.debug("Assistant answered {} characters in {} ms for a {}-character message",
                reply.length(), elapsedMillis(startNanos), message.length());
        return reply;
    }

    private ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private String loadSystemPrompt(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de charger le prompt système de l'assistant.", exception);
        }
    }
}
