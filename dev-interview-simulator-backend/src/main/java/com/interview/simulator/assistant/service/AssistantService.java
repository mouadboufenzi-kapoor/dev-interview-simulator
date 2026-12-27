package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatResult;
import com.interview.simulator.assistant.chat.ChatStreamPart;
import com.interview.simulator.assistant.chat.ThinkBlockStreamFilter;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.dto.AssistantStreamEvent;
import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.rag.KnowledgeHit;
import com.interview.simulator.assistant.rag.KnowledgeRetriever;
import com.interview.simulator.assistant.service.AssistantConversationResolver.Conversation;
import com.interview.simulator.assistant.service.AssistantQuotaService.QuotaStatus;
import com.interview.simulator.assistant.service.AssistantReplyGuard.GuardStatus;
import com.interview.simulator.assistant.service.AssistantReplyGuard.GuardedReply;
import com.interview.simulator.assistant.tools.LaboboToolSession;
import com.interview.simulator.assistant.tools.LaboboToolset;
import com.interview.simulator.assistant.tools.LaboboToolsFactory;
import com.interview.simulator.assistant.usage.AssistantUsageEntry;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.RateLimitExceededException;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    private static final String UNAVAILABLE_MESSAGE = "L'assistant est momentanément indisponible.";
    private static final String EMPTY_MESSAGE_MESSAGE = "Le message est obligatoire.";
    private static final String MESSAGE_TOO_LONG_MESSAGE = "Le message dépasse la longueur maximale autorisée.";
    static final String GUEST_LIMIT_MESSAGE =
            "J'ai beaucoup parlé aujourd'hui 😅 Crée ton compte gratuit pour continuer la discussion, "
                    + "ou reviens demain. Les questions fréquentes (bouton ?) restent disponibles.";
    static final String USER_LIMIT_MESSAGE =
            "Tu as atteint ta limite de messages pour aujourd'hui. Reviens demain, "
                    + "les questions fréquentes (bouton ?) restent disponibles.";
    private static final int HISTORY_MESSAGE_LIMIT = 6;
    static final String FLASH_QUIZ_STEP = "flash-quiz";
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?…])\\s+|\\n+");
    private static final Pattern EMOJI_END = Pattern.compile("([\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}])\\s+");
    private static final Pattern TOOL_ECHO = Pattern.compile("^\\s*bouton prêt\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern BUTTON_CLAIM = Pattern.compile(
            "t'ai préparé|t’ai préparé|voici ta simulation|prête à lancer|prete a lancer|\uD83D\uDC47"
                    + "|bouton[^.!?]*(dessous|sous (ma|cette) réponse|sous ce message)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final AssistantChatGateway chatGateway;
    private final AssistantReplyGuard replyGuard;
    private final AssistantConversationResolver conversationResolver;
    private final KnowledgeRetriever knowledgeRetriever;
    private final AssistantPromptAssembler promptAssembler;
    private final AssistantGlobalRateLimiter globalRateLimiter;
    private final ChatMemory chatMemory;
    private final AssistantUsageRecorder usageRecorder;
    private final UserResolver userResolver;
    private final AssistantQuotaService quotaService;
    private final LaboboToolsFactory toolsFactory;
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
            UserResolver userResolver,
            AssistantQuotaService quotaService) {
        this(chatGateway, replyGuard, conversationResolver, knowledgeRetriever, promptAssembler,
                globalRateLimiter, chatMemory, systemPromptResource, enabled, maxMessageLength,
                usageRecorder, userResolver, quotaService, null);
    }

    @Autowired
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
            UserResolver userResolver,
            AssistantQuotaService quotaService,
            LaboboToolsFactory toolsFactory) {
        this.toolsFactory = toolsFactory;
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
        this.quotaService = quotaService;
    }

    public AssistantChatResponse reply(String message, String conversationId) {
        return reply(message, conversationId, null, null);
    }

    public AssistantChatResponse reply(
            String message, String conversationId, String guestId, String clientAddress) {
        Exchange exchange = openExchange(message, guestId, clientAddress);
        try {
            PreparedChat prepared = prepare(exchange, message, conversationId);
            if (prepared.fixedReply() != null) {
                return new AssistantChatResponse(serveFixedReply(exchange, prepared, message),
                        prepared.conversationId());
            }
            if (exchange.quotaStatus() != QuotaStatus.ALLOWED) {
                String fixed = fixedQuotaMessage(exchange.quotaStatus());
                exchange.record(outcomeFor(exchange.quotaStatus()));
                return new AssistantChatResponse(fixed, prepared.conversationId());
            }
            ChatResult result = chatGateway.chat(prepared.system(), prepared.history(), message);
            exchange.served(result.step(), result.fallbackCount());
            String reply = complete(exchange, prepared, message, result.reply());
            return new AssistantChatResponse(reply, prepared.conversationId());
        } catch (RuntimeException exception) {
            throw failure(exchange, exception);
        }
    }

    public Flux<AssistantStreamEvent> stream(String message, String conversationId) {
        return stream(message, conversationId, null, null);
    }

    public Flux<AssistantStreamEvent> stream(
            String message, String conversationId, String guestId, String clientAddress) {
        Exchange exchange = openExchange(message, guestId, clientAddress);
        PreparedChat prepared;
        try {
            prepared = prepare(exchange, message, conversationId);
        } catch (RuntimeException exception) {
            throw failure(exchange, exception);
        }
        if (prepared.fixedReply() != null) {
            return Flux.concat(
                    Mono.just(new AssistantStreamEvent.Start(prepared.conversationId())),
                    onBlockingThread(() -> new AssistantStreamEvent.Done(
                            serveFixedReply(exchange, prepared, message), prepared.conversationId())));
        }
        if (exchange.quotaStatus() != QuotaStatus.ALLOWED) {
            return fixedQuotaStream(exchange, prepared);
        }
        StringBuilder rawReply = new StringBuilder();
        ThinkBlockStreamFilter thinkFilter = new ThinkBlockStreamFilter();
        LaboboToolset toolset = toolsFactory != null && toolsFactory.enabled()
                ? toolsFactory.create(exchange.authenticatedUserId(), prepared.conversationId())
                : null;
        List<Object> toolList = toolset == null ? List.of() : toolset.tools();
        LaboboToolSession tools = toolset == null ? null : toolset.session();
        Flux<AssistantStreamEvent> body = chatGateway.stream(prepared.system(), prepared.history(), message, toolList)
                .concatMap(part -> switch (part) {
                    case ChatStreamPart.Delta delta -> visibleDelta(delta.text(), rawReply, thinkFilter);
                    case ChatStreamPart.Completed completed ->
                            finishStream(exchange, prepared, message, completed, rawReply, tools);
                })
                .onErrorResume(error -> onBlockingThread(() -> streamFailure(exchange, error)))
                .doOnCancel(() -> exchange.record(AssistantUsageOutcome.CANCELLED));
        return Flux.concat(Mono.just(new AssistantStreamEvent.Start(prepared.conversationId())), body);
    }

    private PreparedChat prepare(Exchange exchange, String message, String conversationId) {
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
        Conversation conversation = conversationResolver.resolve(conversationId);
        exchange.conversation(conversation);
        Optional<String> flashReply = toolsFactory != null
                ? toolsFactory.flashAnswer(conversation.id(), message)
                : Optional.empty();
        if (flashReply.isPresent()) {
            return new PreparedChat(conversation.id(), List.of(), null, flashReply.get());
        }
        QuotaStatus quota = quotaService.checkChat(
                exchange.guestId(), exchange.clientAddress(), exchange.authenticatedUserId());
        if (quota != QuotaStatus.ALLOWED) {
            exchange.quotaStatus(quota);
            return new PreparedChat(conversation.id(), List.of(), null);
        }
        List<Message> history = limitedHistory(conversation.history());
        List<KnowledgeHit> hits = knowledgeRetriever.retrieve(message, previousUserMessage(history));
        return new PreparedChat(conversation.id(), history, promptAssembler.assemble(systemPrompt, hits));
    }

    private Flux<AssistantStreamEvent> fixedQuotaStream(Exchange exchange, PreparedChat prepared) {
        boolean guest = exchange.quotaStatus() == QuotaStatus.GUEST_LIMIT;
        String action = guest ? AssistantStreamEvent.ACTION_SIGNUP : null;
        exchange.record(outcomeFor(exchange.quotaStatus()));
        return Flux.just(
                new AssistantStreamEvent.Start(prepared.conversationId()),
                new AssistantStreamEvent.Done(fixedQuotaMessage(exchange.quotaStatus()),
                        prepared.conversationId(), action));
    }

    private String serveFixedReply(Exchange exchange, PreparedChat prepared, String message) {
        chatMemory.add(prepared.conversationId(),
                List.of(new UserMessage(message), new AssistantMessage(prepared.fixedReply())));
        exchange.served(FLASH_QUIZ_STEP, 0);
        exchange.record(AssistantUsageOutcome.ANSWERED);
        return prepared.fixedReply();
    }

    private String fixedQuotaMessage(QuotaStatus status) {
        return status == QuotaStatus.USER_LIMIT ? USER_LIMIT_MESSAGE : GUEST_LIMIT_MESSAGE;
    }

    private String complete(Exchange exchange, PreparedChat prepared, String message, String rawReply) {
        GuardedReply guarded = replyGuard.clean(rawReply);
        String reply = guarded.text();
        if (reply.isEmpty()) {
            log.warn("Assistant model returned an empty reply after {} ms", exchange.elapsedMillis());
            throw unavailable();
        }
        chatMemory.add(prepared.conversationId(), List.of(new UserMessage(message), new AssistantMessage(reply)));
        log.debug("Assistant answered {} characters in {} ms for a {}-character message",
                reply.length(), exchange.elapsedMillis(), message.length());
        AssistantUsageOutcome outcome = outcomeFor(guarded.status());
        if (outcome == AssistantUsageOutcome.ANSWERED) {
            quotaService.recordChat(
                    exchange.guestId(), exchange.clientAddress(), exchange.authenticatedUserId());
        }
        exchange.record(outcome);
        return reply;
    }

    private Flux<AssistantStreamEvent> visibleDelta(
            String text, StringBuilder rawReply, ThinkBlockStreamFilter thinkFilter) {
        rawReply.append(text);
        String visible = thinkFilter.accept(text);
        return visible.isEmpty() ? Flux.empty() : Flux.just(new AssistantStreamEvent.Delta(visible));
    }

    private Flux<AssistantStreamEvent> finishStream(
            Exchange exchange,
            PreparedChat prepared,
            String message,
            ChatStreamPart.Completed completed,
            StringBuilder rawReply,
            LaboboToolSession tools) {
        exchange.served(completed.step(), completed.fallbackCount());
        return onBlockingThread(() -> {
            String raw = withoutToolEcho(rawReply.toString());
            DebriefNextStep suggestion = tools == null ? null : tools.suggestion()
                    .or(() -> toolsFactory.inferSuggestion(tools, message, raw))
                    .orElse(null);
            String reply = suggestion == null ? withoutButtonClaims(raw) : raw;
            return new AssistantStreamEvent.Done(
                    complete(exchange, prepared, message, reply), prepared.conversationId(), null, suggestion);
        });
    }

    static String withoutButtonClaims(String reply) {
        return withoutSentences(reply, BUTTON_CLAIM);
    }

    static String withoutToolEcho(String reply) {
        return withoutSentences(reply, TOOL_ECHO);
    }

    private static String withoutSentences(String reply, Pattern unwanted) {
        String[] sentences = SENTENCE_END.split(EMOJI_END.matcher(reply.strip()).replaceAll("$1\n"));
        StringBuilder kept = new StringBuilder();
        for (String sentence : sentences) {
            if (unwanted.matcher(sentence).find()) {
                continue;
            }
            if (!kept.isEmpty()) {
                kept.append(' ');
            }
            kept.append(sentence);
        }
        return kept.isEmpty() ? reply : kept.toString();
    }

    private AssistantStreamEvent streamFailure(Exchange exchange, Throwable error) {
        RuntimeException cause = error instanceof RuntimeException runtime
                ? runtime
                : new IllegalStateException(error);
        RuntimeException failure = failure(exchange, cause);
        if (failure instanceof ApiException apiException) {
            return new AssistantStreamEvent.Failure(apiException.getStatus().value(), apiException.getMessage());
        }
        return new AssistantStreamEvent.Failure(HttpStatus.SERVICE_UNAVAILABLE.value(), UNAVAILABLE_MESSAGE);
    }

    private Flux<AssistantStreamEvent> onBlockingThread(Callable<AssistantStreamEvent> task) {
        return Mono.fromCallable(task).subscribeOn(Schedulers.boundedElastic()).flux();
    }

    private RuntimeException failure(Exchange exchange, RuntimeException exception) {
        if (exception instanceof RateLimitExceededException) {
            exchange.record(AssistantUsageOutcome.RATE_LIMITED_GLOBAL);
            return exception;
        }
        if (exception instanceof ApiException apiException) {
            exchange.record(outcomeFor(apiException));
            return apiException;
        }
        log.warn("Assistant model call failed ({}) after {} ms",
                exception.getClass().getSimpleName(), exchange.elapsedMillis());
        exchange.record(AssistantUsageOutcome.UNAVAILABLE);
        return unavailable();
    }

    private Exchange openExchange(String message, String guestId, String clientAddress) {
        Optional<User> authenticated = userResolver.currentAuthenticatedOrNull();
        return new Exchange(
                authenticated.isPresent(),
                authenticated.map(User::getId).orElse(null),
                message == null ? 0 : message.length(),
                guestId,
                clientAddress);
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

    private AssistantUsageOutcome outcomeFor(QuotaStatus status) {
        return status == QuotaStatus.USER_LIMIT
                ? AssistantUsageOutcome.CHAT_USER_LIMIT
                : AssistantUsageOutcome.CHAT_GUEST_LIMIT;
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

    private boolean isConversationKept(AssistantUsageOutcome outcome) {
        return outcome == AssistantUsageOutcome.ANSWERED
                || outcome == AssistantUsageOutcome.GUARD_CODE
                || outcome == AssistantUsageOutcome.GUARD_LANGUAGE;
    }

    private ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }

    private String loadSystemPrompt(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de charger le prompt système de l'assistant.", exception);
        }
    }

    private record PreparedChat(String conversationId, List<Message> history, String system, String fixedReply) {

        PreparedChat(String conversationId, List<Message> history, String system) {
            this(conversationId, history, system, null);
        }
    }

    private final class Exchange {

        private final long startNanos = System.nanoTime();
        private final boolean authenticated;
        private final Long authenticatedUserId;
        private final int messageLength;
        private final String guestId;
        private final String clientAddress;
        private final AtomicBoolean recorded = new AtomicBoolean();
        private volatile Conversation conversation;
        private volatile String chatStep;
        private volatile int fallbackCount;
        private volatile QuotaStatus quotaStatus = QuotaStatus.ALLOWED;

        private Exchange(
                boolean authenticated,
                Long authenticatedUserId,
                int messageLength,
                String guestId,
                String clientAddress) {
            this.authenticated = authenticated;
            this.authenticatedUserId = authenticatedUserId;
            this.messageLength = messageLength;
            this.guestId = guestId;
            this.clientAddress = clientAddress;
        }

        void conversation(Conversation resolved) {
            conversation = resolved;
        }

        void quotaStatus(QuotaStatus status) {
            quotaStatus = status;
        }

        QuotaStatus quotaStatus() {
            return quotaStatus;
        }

        String guestId() {
            return guestId;
        }

        String clientAddress() {
            return clientAddress;
        }

        Long authenticatedUserId() {
            return authenticatedUserId;
        }

        void served(String step, int fallbacks) {
            chatStep = step;
            fallbackCount = fallbacks;
        }

        long elapsedMillis() {
            return (System.nanoTime() - startNanos) / 1_000_000L;
        }

        void record(AssistantUsageOutcome outcome) {
            if (!recorded.compareAndSet(false, true)) {
                return;
            }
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
                    (int) Math.min(Integer.MAX_VALUE, elapsedMillis()),
                    messageLength));
        }
    }
}
