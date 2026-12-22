package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatResult;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.rag.KnowledgeHit;
import com.interview.simulator.assistant.rag.KnowledgeRetriever;
import com.interview.simulator.assistant.service.AssistantConversationResolver.Conversation;
import com.interview.simulator.assistant.service.AssistantReplyGuard.GuardStatus;
import com.interview.simulator.assistant.service.AssistantReplyGuard.GuardedReply;
import com.interview.simulator.assistant.usage.AssistantUsageEntry;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.RateLimitExceededException;
import com.interview.simulator.user.service.UserResolver;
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
import java.time.LocalDateTime;
import java.util.List;

@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    private static final String UNAVAILABLE_MESSAGE = "L'assistant est momentanément indisponible.";
    private static final String EMPTY_MESSAGE_MESSAGE = "Le message est obligatoire.";
    private static final String MESSAGE_TOO_LONG_MESSAGE = "Le message dépasse la longueur maximale autorisée.";
    private static final int HISTORY_MESSAGE_LIMIT = 6;

    private final AssistantChatGateway chatGateway;
    private final AssistantReplyGuard replyGuard;
    private final AssistantConversationResolver conversationResolver;
    private final KnowledgeRetriever knowledgeRetriever;
    private final AssistantPromptAssembler promptAssembler;
    private final AssistantGlobalRateLimiter globalRateLimiter;
    private final ChatMemory chatMemory;
    private final AssistantUsageRecorder usageRecorder;
    private final UserResolver userResolver;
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
            @Value("${app.assistant.max-message-length:500}") int maxMessageLength,
            AssistantUsageRecorder usageRecorder,
            UserResolver userResolver) {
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
        this.usageRecorder = usageRecorder;
        this.userResolver = userResolver;
    }

    public AssistantChatResponse reply(String message, String conversationId) {
        long startNanos = System.nanoTime();
        boolean authenticated = userResolver.currentAuthenticatedOrNull().isPresent();
        int messageLength = message == null ? 0 : message.length();
        Conversation conversation = null;
        String chatStep = null;
        int fallbackCount = 0;
        try {
            if (!enabled) {
                throw unavailable();
            }
            if (message == null || message.isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, EMPTY_MESSAGE_MESSAGE);
            }
            if (message.length() > maxMessageLength) {
                throw new ApiException(HttpStatus.BAD_REQUEST, MESSAGE_TOO_LONG_MESSAGE);
            }
            globalRateLimiter.check();
            conversation = conversationResolver.resolve(conversationId);
            List<Message> history = limitedHistory(conversation.history());
            List<KnowledgeHit> hits = knowledgeRetriever.retrieve(message, previousUserMessage(history));
            String system = promptAssembler.assemble(systemPrompt, hits);
            ChatResult result = chatGateway.chat(system, history, message);
            chatStep = result.step();
            fallbackCount = result.fallbackCount();
            GuardedReply guarded = replyGuard.clean(result.reply());
            String reply = guarded.text();
            if (reply.isEmpty()) {
                log.warn("Assistant model returned an empty reply after {} ms", elapsedMillis(startNanos));
                throw unavailable();
            }
            chatMemory.add(conversation.id(), List.of(new UserMessage(message), new AssistantMessage(reply)));
            log.debug("Assistant answered {} characters in {} ms for a {}-character message",
                    reply.length(), elapsedMillis(startNanos), message.length());
            AssistantUsageOutcome outcome = outcomeFor(guarded.status());
            recordUsage(conversation, authenticated, outcome, chatStep, fallbackCount, startNanos, messageLength);
            return new AssistantChatResponse(reply, conversation.id());
        } catch (RateLimitExceededException exception) {
            recordUsage(conversation, authenticated, AssistantUsageOutcome.RATE_LIMITED_GLOBAL, chatStep,
                    fallbackCount, startNanos, messageLength);
            throw exception;
        } catch (ApiException exception) {
            recordUsage(conversation, authenticated, outcomeFor(exception), chatStep, fallbackCount,
                    startNanos, messageLength);
            throw exception;
        } catch (RuntimeException exception) {
            log.warn("Assistant model call failed ({}) after {} ms",
                    exception.getClass().getSimpleName(), elapsedMillis(startNanos));
            recordUsage(conversation, authenticated, AssistantUsageOutcome.UNAVAILABLE, chatStep, fallbackCount,
                    startNanos, messageLength);
            throw unavailable();
        }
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

    private AssistantUsageOutcome outcomeFor(GuardStatus status) {
        return switch (status) {
            case PASSED -> AssistantUsageOutcome.ANSWERED;
            case CODE -> AssistantUsageOutcome.GUARD_CODE;
            case LANGUAGE -> AssistantUsageOutcome.GUARD_LANGUAGE;
        };
    }

    private AssistantUsageOutcome outcomeFor(ApiException exception) {
        if (AssistantChatGateway.BUSY_MESSAGE.equals(exception.getMessage())) {
            return AssistantUsageOutcome.BUSY;
        }
        if (UNAVAILABLE_MESSAGE.equals(exception.getMessage())) {
            return AssistantUsageOutcome.UNAVAILABLE;
        }
        return AssistantUsageOutcome.INVALID;
    }

    private void recordUsage(
            Conversation conversation,
            boolean authenticated,
            AssistantUsageOutcome outcome,
            String chatStep,
            int fallbackCount,
            long startNanos,
            int messageLength) {
        boolean newConversation = conversation != null
                && conversation.newConversation()
                && isConversationKept(outcome);
        usageRecorder.record(new AssistantUsageEntry(
                LocalDateTime.now(),
                newConversation,
                authenticated,
                outcome,
                chatStep,
                fallbackCount,
                (int) Math.min(Integer.MAX_VALUE, elapsedMillis(startNanos)),
                messageLength));
    }

    private boolean isConversationKept(AssistantUsageOutcome outcome) {
        return outcome == AssistantUsageOutcome.ANSWERED
                || outcome == AssistantUsageOutcome.GUARD_CODE
                || outcome == AssistantUsageOutcome.GUARD_LANGUAGE;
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
