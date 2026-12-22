package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.rag.KnowledgeHit;
import com.interview.simulator.assistant.rag.KnowledgeRetriever;
import com.interview.simulator.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    private static final String UNAVAILABLE_MESSAGE = "L'assistant est momentanément indisponible.";
    private static final String MESSAGE_TOO_LONG_MESSAGE = "Le message dépasse la longueur maximale autorisée.";
    private static final int HISTORY_MESSAGE_LIMIT = 6;

    private final AssistantChatGateway chatGateway;
    private final AssistantReplyGuard replyGuard;
    private final AssistantConversationResolver conversationResolver;
    private final KnowledgeRetriever knowledgeRetriever;
    private final AssistantPromptAssembler promptAssembler;
    private final AssistantGlobalRateLimiter globalRateLimiter;
    private final ChatMemory chatMemory;
    private final String systemPrompt;
    private final boolean enabled;
    private final int maxMessageLength;

    public AssistantService(
            AssistantChatGateway chatGateway,
            AssistantReplyGuard replyGuard,
            AssistantConversationResolver conversationResolver,
            KnowledgeRetriever knowledgeRetriever,
            AssistantPromptAssembler promptAssembler,
            AssistantGlobalRateLimiter globalRateLimiter,
            ChatMemory chatMemory,
            @Value("classpath:prompts/assistant-system.st") Resource systemPromptResource,
            @Value("${app.assistant.enabled:true}") boolean enabled,
            @Value("${app.assistant.max-message-length:500}") int maxMessageLength) {
        this.chatGateway = chatGateway;
        this.replyGuard = replyGuard;
        this.conversationResolver = conversationResolver;
        this.knowledgeRetriever = knowledgeRetriever;
        this.promptAssembler = promptAssembler;
        this.globalRateLimiter = globalRateLimiter;
        this.chatMemory = chatMemory;
        this.systemPrompt = loadSystemPrompt(systemPromptResource);
        this.enabled = enabled;
        this.maxMessageLength = maxMessageLength;
    }

    public AssistantChatResponse reply(String message, String conversationId) {
        if (!enabled) {
            throw unavailable();
        }
        if (message.length() > maxMessageLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, MESSAGE_TOO_LONG_MESSAGE);
        }
        globalRateLimiter.check();
        AssistantConversationResolver.Conversation conversation =
                conversationResolver.resolve(conversationId);
        long startNanos = System.nanoTime();
        String rawReply;
        try {
            List<KnowledgeHit> hits = knowledgeRetriever.retrieve(
                    message, previousUserMessage(conversation.history()));
            String system = promptAssembler.assemble(systemPrompt, hits);
            rawReply = chatGateway.chat(system, limitedHistory(conversation.history()), message);
        } catch (ApiException exception) {
            throw exception;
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
        chatMemory.add(conversation.id(), List.of(new UserMessage(message), new AssistantMessage(reply)));
        log.debug("Assistant answered {} characters in {} ms for a {}-character message",
                reply.length(), elapsedMillis(startNanos), message.length());
        return new AssistantChatResponse(reply, conversation.id());
    }

    private List<Message> limitedHistory(List<Message> history) {
        if (history.size() <= HISTORY_MESSAGE_LIMIT) {
            return history;
        }
        return List.copyOf(history.subList(history.size() - HISTORY_MESSAGE_LIMIT, history.size()));
    }

    private String previousUserMessage(List<Message> history) {
        for (int index = history.size() - 1; index >= 0; index--) {
            Message message = history.get(index);
            if (message.getMessageType() == MessageType.USER) {
                return message.getText();
            }
        }
        return null;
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
