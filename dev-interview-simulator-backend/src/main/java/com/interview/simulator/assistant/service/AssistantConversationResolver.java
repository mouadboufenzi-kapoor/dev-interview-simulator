package com.interview.simulator.assistant.service;

import com.interview.simulator.exception.ApiException;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class AssistantConversationResolver {

    static final String INVALID_CONVERSATION_ID_MESSAGE = "L'identifiant de conversation est invalide.";

    private final ChatMemory chatMemory;

    public AssistantConversationResolver(ChatMemory chatMemory) {
        this.chatMemory = chatMemory;
    }

    public Conversation resolve(String requestedConversationId) {
        if (requestedConversationId == null) {
            return new Conversation(newConversationId(), List.of(), true);
        }
        UUID parsedConversationId = parseCanonicalUuid(requestedConversationId);
        if (parsedConversationId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, INVALID_CONVERSATION_ID_MESSAGE);
        }
        String conversationId = parsedConversationId.toString();
        List<Message> history = chatMemory.get(conversationId);
        if (history.isEmpty()) {
            return new Conversation(newConversationId(), List.of(), true);
        }
        return new Conversation(conversationId, List.copyOf(history), false);
    }

    private String newConversationId() {
        return UUID.randomUUID().toString();
    }

    private UUID parseCanonicalUuid(String value) {
        try {
            UUID parsed = UUID.fromString(value);
            return parsed.toString().equalsIgnoreCase(value) ? parsed : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public record Conversation(String id, List<Message> history, boolean newConversation) {
    }
}
