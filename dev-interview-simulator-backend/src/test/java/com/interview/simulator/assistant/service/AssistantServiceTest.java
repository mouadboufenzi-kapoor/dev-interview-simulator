package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatClientStep;
import com.interview.simulator.assistant.chat.ChatProvider;
import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.assistant.dto.AssistantStreamEvent;
import com.interview.simulator.assistant.rag.KnowledgeHit;
import com.interview.simulator.assistant.rag.KnowledgeRetriever;
import com.interview.simulator.assistant.service.AssistantQuotaService.QuotaStatus;
import com.interview.simulator.assistant.usage.AssistantUsageEntry;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.assistant.usage.GuestAssistantUsageRepository;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserResolver;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.RateLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AssistantServiceTest {

    private static final Resource SYSTEM_PROMPT = new ClassPathResource("prompts/assistant-system.st");
    private static final int MAX_MESSAGE_LENGTH = 500;
    private static final int WINDOW_SIZE = 10;
    private static final Duration STREAM_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration BLOCK_TIMEOUT = Duration.ofSeconds(5);

    private ChatModel chatModel;
    private InMemoryChatMemoryRepository repository;
    private ChatMemory memory;
    private KnowledgeRetriever knowledgeRetriever;
    private AssistantReplyGuard replyGuard;
    private AssistantConversationResolver resolver;
    private AssistantChatGateway gateway;
    private AssistantUsageRecorder usageRecorder;
    private UserResolver userResolver;
    private AssistantQuotaService quotaService;
    private AssistantService service;
    private AssistantService disabledService;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        repository = new InMemoryChatMemoryRepository();
        memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(WINDOW_SIZE)
                .build();
        replyGuard = new AssistantReplyGuard();
        resolver = new AssistantConversationResolver(memory);
        knowledgeRetriever = mock(KnowledgeRetriever.class);
        given(knowledgeRetriever.retrieve(any(), any())).willReturn(List.of());
        usageRecorder = mock(AssistantUsageRecorder.class);
        userResolver = mock(UserResolver.class);
        quotaService = mock(AssistantQuotaService.class);
        given(quotaService.checkChat(any(), any(), any())).willReturn(QuotaStatus.ALLOWED);
        AssistantPromptAssembler promptAssembler = new AssistantPromptAssembler();
        gateway = new AssistantChatGateway(
                List.of(new ChatClientStep(ChatProvider.OLLAMA, "ollama", ChatClient.builder(chatModel).build())),
                Map.of(ChatProvider.OLLAMA, new Semaphore(1)),
                Map.of(ChatProvider.OLLAMA, STREAM_TIMEOUT),
                Duration.ofSeconds(5),
                Duration.ofSeconds(60),
                Clock.systemUTC());
        service = new AssistantService(
                gateway, replyGuard, resolver, knowledgeRetriever,
                promptAssembler, new AssistantGlobalRateLimiter(60, 2000), memory,
                SYSTEM_PROMPT, true, MAX_MESSAGE_LENGTH, usageRecorder, userResolver, quotaService);
        disabledService = new AssistantService(
                gateway, replyGuard, resolver, knowledgeRetriever,
                promptAssembler, new AssistantGlobalRateLimiter(60, 2000), memory,
                SYSTEM_PROMPT, false, MAX_MESSAGE_LENGTH, usageRecorder, userResolver, quotaService);
    }

    @Test
    void firstMessageWithoutConversationIdGeneratesIdAndStoresExchange() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response(" \u003cthink\u003e réflexion interne\u003c/think\u003e\n  Voici une réponse courte.  "));

        AssistantChatResponse reply = service.reply("Bonjour", null);

        assertNotNull(reply.conversationId());
        assertEquals(reply.conversationId(), UUID.fromString(reply.conversationId()).toString());
        assertEquals("Voici une réponse courte.", reply.reply());
        List<Message> stored = memory.get(reply.conversationId());
        assertEquals(2, stored.size());
        assertEquals(MessageType.USER, stored.get(0).getMessageType());
        assertEquals("Bonjour", stored.get(0).getText());
        assertEquals(MessageType.ASSISTANT, stored.get(1).getMessageType());
        assertEquals("Voici une réponse courte.", stored.get(1).getText());
    }

    @Test
    void secondMessageWithSameConversationIdSendsHistoryToModel() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("Première réponse"), response("Deuxième réponse"));

        AssistantChatResponse first = service.reply("Quel profil pour le cloud ?", null);
        AssistantChatResponse second = service.reply("Et pour la sécurité ?", first.conversationId());

        assertEquals(first.conversationId(), second.conversationId());
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).call(captor.capture());
        List<Message> instructions = captor.getAllValues().get(1).getInstructions();
        assertEquals(4, instructions.size());
        assertEquals(MessageType.SYSTEM, instructions.get(0).getMessageType());
        assertEquals(MessageType.USER, instructions.get(1).getMessageType());
        assertEquals("Quel profil pour le cloud ?", instructions.get(1).getText());
        assertEquals(MessageType.ASSISTANT, instructions.get(2).getMessageType());
        assertEquals("Première réponse", instructions.get(2).getText());
        assertEquals(MessageType.USER, instructions.get(3).getMessageType());
        assertEquals("Et pour la sécurité ?", instructions.get(3).getText());
        assertEquals(4, memory.get(first.conversationId()).size());
    }

    @Test
    void unknownUuidGeneratesNewConversationId() {
        String unknownId = "11111111-1111-1111-1111-111111111111";
        given(chatModel.call(any(Prompt.class))).willReturn(response("Réponse"));

        AssistantChatResponse reply = service.reply("Bonjour", unknownId);

        assertNotEquals(unknownId, reply.conversationId());
        assertEquals(reply.conversationId(), UUID.fromString(reply.conversationId()).toString());
        assertTrue(memory.get(unknownId).isEmpty());
        assertEquals(2, memory.get(reply.conversationId()).size());
    }

    @Test
    void malformedConversationIdReturnsBadRequestWithoutModelCall() {
        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour", "pas-un-uuid"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals(AssistantConversationResolver.INVALID_CONVERSATION_ID_MESSAGE, exception.getMessage());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void modelErrorStoresNothing() {
        given(chatModel.call(any(Prompt.class)))
                .willThrow(new IllegalStateException("Ollama injoignable"));

        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        assertTrue(repository.findConversationIds().isEmpty());
    }

    @Test
    void guardReplacedReplyIsStoredCleaned() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("Voici du code :\n```python\nprint('bonjour')\n```"));

        AssistantChatResponse reply = service.reply("Écris-moi une fonction Python.", null);

        assertEquals(AssistantReplyGuard.CODE_BLOCK_REFUSAL, reply.reply());
        List<Message> stored = memory.get(reply.conversationId());
        assertEquals(AssistantReplyGuard.CODE_BLOCK_REFUSAL, stored.get(1).getText());
    }

    @Test
    void sendsOnlyLastSixHistoryMessagesToModel() {
        given(chatModel.call(any(Prompt.class))).willReturn(
                response("r1"), response("r2"), response("r3"), response("r4"),
                response("r5"), response("r6"), response("r7"));

        String conversationId = service.reply("q1", null).conversationId();
        for (int index = 2; index <= 6; index++) {
            conversationId = service.reply("q" + index, conversationId).conversationId();
        }
        assertEquals(10, memory.get(conversationId).size());
        service.reply("q7", conversationId);

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(7)).call(captor.capture());
        List<Message> instructions = captor.getAllValues().get(6).getInstructions();
        assertEquals(8, instructions.size());
        assertEquals(MessageType.SYSTEM, instructions.get(0).getMessageType());
        assertEquals("q4", instructions.get(1).getText());
        assertEquals("r6", instructions.get(6).getText());
        assertEquals("q7", instructions.get(7).getText());
        assertTrue(instructions.stream().noneMatch(message -> "q1".equals(message.getText())));
        assertTrue(instructions.stream().noneMatch(message -> "q2".equals(message.getText())));
    }

    @Test
    void emptyReplyReturnsServiceUnavailableAndStoresNothing() {
        given(chatModel.call(any(Prompt.class))).willReturn(response("    \u003cthink\u003eblanc\u003c/think\u003e   "));

        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        assertTrue(repository.findConversationIds().isEmpty());
    }

    @Test
    void retrievedChunksAreInjectedIntoSystemPrompt() {
        given(knowledgeRetriever.retrieve(eq("Quels sont les niveaux ?"), isNull()))
                .willReturn(List.of(new KnowledgeHit("niveaux", "Les niveaux et leurs libellés", "Texte de la fiche.")));
        given(chatModel.call(any(Prompt.class))).willReturn(response("Réponse"));

        service.reply("Quels sont les niveaux ?", null);

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        String systemPrompt = captor.getValue().getInstructions().get(0).getText();
        assertTrue(systemPrompt.contains("<contexte>"));
        assertTrue(systemPrompt.contains("[niveaux › Les niveaux et leurs libellés]\nTexte de la fiche."));
        assertTrue(systemPrompt.contains("</contexte>"));
    }

    @Test
    void shortFollowUpSearchesWithPreviousUserMessage() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("Première réponse"), response("Deuxième réponse"));

        AssistantChatResponse first = service.reply("Quel profil pour le cloud ?", null);
        service.reply("Et pour la sécurité ?", first.conversationId());

        verify(knowledgeRetriever).retrieve("Et pour la sécurité ?", "Quel profil pour le cloud ?");
    }

    @Test
    void embeddingErrorReturnsServiceUnavailableAndStoresNothing() {
        given(knowledgeRetriever.retrieve(any(), any()))
                .willThrow(new IllegalStateException("Ollama injoignable"));

        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        verify(chatModel, never()).call(any(Prompt.class));
        assertTrue(repository.findConversationIds().isEmpty());
    }

    @Test
    void disabledAssistantReturnsServiceUnavailableWithoutModelCall() {
        ApiException exception = assertThrows(ApiException.class, () -> disabledService.reply("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void tooLongMessageReturnsBadRequestWithoutModelCall() {
        String longMessage = "a".repeat(MAX_MESSAGE_LENGTH + 1);

        ApiException exception = assertThrows(ApiException.class, () -> service.reply(longMessage, null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void globalLimitStopsBeforeEmbeddingAndModelCall() {
        AssistantService limitedService = new AssistantService(
                gateway, replyGuard, resolver, knowledgeRetriever,
                new AssistantPromptAssembler(), new AssistantGlobalRateLimiter(1, 1), memory,
                SYSTEM_PROMPT, true, MAX_MESSAGE_LENGTH, usageRecorder, userResolver, quotaService);
        given(chatModel.call(any(Prompt.class))).willReturn(response("Réponse"));
        limitedService.reply("Bonjour", null);

        RateLimitExceededException exception = assertThrows(RateLimitExceededException.class,
                () -> limitedService.reply("Encore", null));

        assertEquals(AssistantGlobalRateLimiter.GLOBAL_LIMIT_MESSAGE, exception.getMessage());
        verify(knowledgeRetriever, times(1)).retrieve(any(), any());
        verify(chatModel, times(1)).call(any(Prompt.class));
        ArgumentCaptor<AssistantUsageEntry> captor = ArgumentCaptor.forClass(AssistantUsageEntry.class);
        verify(usageRecorder, times(2)).record(captor.capture());
        assertEquals(AssistantUsageOutcome.ANSWERED, captor.getAllValues().get(0).outcome());
        assertEquals(AssistantUsageOutcome.RATE_LIMITED_GLOBAL, captor.getAllValues().get(1).outcome());
    }

    @Test
    void recordsAnsweredUsage() {
        given(chatModel.call(any(Prompt.class))).willReturn(response("Réponse"));

        service.reply("Bonjour", null);

        AssistantUsageEntry entry = singleRecordedEntry();
        assertEquals(AssistantUsageOutcome.ANSWERED, entry.outcome());
        assertEquals("ollama", entry.chatStep());
        assertEquals(0, entry.fallbackCount());
        assertTrue(entry.newConversation());
        assertTrue(!entry.authenticated());
        assertEquals("Bonjour".length(), entry.messageLength());
    }

    @Test
    void recordsAuthenticatedUsage() {
        given(userResolver.currentAuthenticatedOrNull()).willReturn(Optional.of(mock(User.class)));
        given(chatModel.call(any(Prompt.class))).willReturn(response("Réponse"));

        service.reply("Bonjour", null);

        assertTrue(singleRecordedEntry().authenticated());
    }

    @Test
    void recordsCodeGuardOutcome() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("Voici du code :\n```python\nprint('bonjour')\n```"));

        service.reply("Écris-moi une fonction Python.", null);

        AssistantUsageEntry entry = singleRecordedEntry();
        assertEquals(AssistantUsageOutcome.GUARD_CODE, entry.outcome());
        assertEquals("ollama", entry.chatStep());
        assertTrue(entry.newConversation());
    }

    @Test
    void recordsLanguageGuardOutcome() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("The assistant is not available right now. Please try again later."));

        service.reply("Hello", null);

        AssistantUsageEntry entry = singleRecordedEntry();
        assertEquals(AssistantUsageOutcome.GUARD_LANGUAGE, entry.outcome());
        assertEquals("ollama", entry.chatStep());
    }

    @Test
    void recordsUnavailableOutcomeWhenModelFails() {
        given(chatModel.call(any(Prompt.class)))
                .willThrow(new IllegalStateException("Ollama injoignable"));

        assertThrows(ApiException.class, () -> service.reply("Bonjour", null));

        assertEquals(AssistantUsageOutcome.UNAVAILABLE, singleRecordedEntry().outcome());
    }

    @Test
    void recordsInvalidOutcomeWhenMessageIsTooLong() {
        String longMessage = "a".repeat(MAX_MESSAGE_LENGTH + 1);

        assertThrows(ApiException.class, () -> service.reply(longMessage, null));

        AssistantUsageEntry entry = singleRecordedEntry();
        assertEquals(AssistantUsageOutcome.INVALID, entry.outcome());
        assertEquals(MAX_MESSAGE_LENGTH + 1, entry.messageLength());
    }

    @Test
    void recordsInvalidOutcomeWhenConversationIdIsMalformed() {
        assertThrows(ApiException.class, () -> service.reply("Bonjour", "pas-un-uuid"));

        assertEquals(AssistantUsageOutcome.INVALID, singleRecordedEntry().outcome());
    }

    @Test
    void recordsBusyOutcomeWhenSemaphoreIsSaturated() throws InterruptedException {
        Semaphore semaphore = new Semaphore(1);
        semaphore.acquire();
        try {
            AssistantChatGateway busyGateway = new AssistantChatGateway(
                    List.of(new ChatClientStep(ChatProvider.OLLAMA, "ollama", ChatClient.builder(chatModel).build())),
                    Map.of(ChatProvider.OLLAMA, semaphore),
                    Map.of(ChatProvider.OLLAMA, STREAM_TIMEOUT),
                    Duration.ofMillis(10),
                    Duration.ofSeconds(60),
                    Clock.systemUTC());
            AssistantService busyService = new AssistantService(
                    busyGateway, replyGuard, resolver, knowledgeRetriever,
                    new AssistantPromptAssembler(), new AssistantGlobalRateLimiter(60, 2000), memory,
                    SYSTEM_PROMPT, true, MAX_MESSAGE_LENGTH, usageRecorder, userResolver, quotaService);

            ApiException exception = assertThrows(ApiException.class,
                    () -> busyService.reply("Bonjour", null));

            assertEquals(AssistantChatGateway.BUSY_MESSAGE, exception.getMessage());
            assertEquals(AssistantUsageOutcome.BUSY, singleRecordedEntry().outcome());
        } finally {
            semaphore.release();
        }
    }

    @Test
    void streamSendsStartDeltasWithoutThinkingAndDoneWithCleanedReply() {
        given(chatModel.stream(any(Prompt.class))).willReturn(Flux.just(
                response("\u003cthink\u003eplan\u003c/thi"), response("nk\u003e**Salut** "), response("toi")));

        List<AssistantStreamEvent> events = service.stream("Bonjour", null).collectList().block(BLOCK_TIMEOUT);

        AssistantStreamEvent.Start start = (AssistantStreamEvent.Start) events.get(0);
        assertEquals("**Salut** toi", joinedDeltas(events));
        AssistantStreamEvent.Done done = (AssistantStreamEvent.Done) events.get(events.size() - 1);
        assertEquals("Salut toi", done.reply());
        assertEquals(start.conversationId(), done.conversationId());
        List<Message> stored = memory.get(done.conversationId());
        assertEquals(2, stored.size());
        assertEquals("Salut toi", stored.get(1).getText());
        assertEquals(AssistantUsageOutcome.ANSWERED, singleRecordedEntry().outcome());
    }

    @Test
    void streamReplacesCodeBlockWithGuardRefusalInDoneEvent() {
        given(chatModel.stream(any(Prompt.class))).willReturn(Flux.just(
                response("```java\n"), response("int x = 1;\n```")));

        List<AssistantStreamEvent> events = service.stream("Écris du code", null).collectList().block(BLOCK_TIMEOUT);

        AssistantStreamEvent.Done done = (AssistantStreamEvent.Done) events.get(events.size() - 1);
        assertEquals(AssistantReplyGuard.CODE_BLOCK_REFUSAL, done.reply());
        assertEquals(AssistantUsageOutcome.GUARD_CODE, singleRecordedEntry().outcome());
    }

    @Test
    void streamProviderFailureEndsWithErrorEvent() {
        given(chatModel.stream(any(Prompt.class))).willReturn(Flux.error(new IllegalStateException("panne")));

        List<AssistantStreamEvent> events = service.stream("Bonjour", null).collectList().block(BLOCK_TIMEOUT);

        assertEquals(2, events.size());
        AssistantStreamEvent.Failure failure = (AssistantStreamEvent.Failure) events.get(1);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE.value(), failure.status());
        assertEquals(AssistantUsageOutcome.UNAVAILABLE, singleRecordedEntry().outcome());
    }

    @Test
    void streamRejectsDisabledAssistantBeforeOpeningStream() {
        ApiException exception = assertThrows(ApiException.class, () -> disabledService.stream("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals(AssistantUsageOutcome.UNAVAILABLE, singleRecordedEntry().outcome());
    }

    @Test
    void cancelledStreamIsRecordedAndNotStoredInMemory() throws InterruptedException {
        given(chatModel.stream(any(Prompt.class))).willReturn(
                Flux.concat(Flux.just(response("Début ")), Flux.never()));
        CountDownLatch firstDelta = new CountDownLatch(1);
        List<String> conversationIds = new CopyOnWriteArrayList<>();

        Disposable subscription = service.stream("Bonjour", null).subscribe(event -> {
            if (event instanceof AssistantStreamEvent.Start start) {
                conversationIds.add(start.conversationId());
            }
            if (event instanceof AssistantStreamEvent.Delta) {
                firstDelta.countDown();
            }
        });
        assertTrue(firstDelta.await(BLOCK_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
        subscription.dispose();

        assertEquals(AssistantUsageOutcome.CANCELLED, singleRecordedEntry().outcome());
        assertTrue(memory.get(conversationIds.get(0)).isEmpty());
    }

    @Test
    void guestChatLimitReturnsFixedResponseWithSignupActionWithoutModelCall() {
        given(quotaService.checkChat("guest-1", "203.0.113.7", null)).willReturn(QuotaStatus.GUEST_LIMIT);

        List<AssistantStreamEvent> events = service.stream("Bonjour", null, "guest-1", "203.0.113.7")
                .collectList().block(BLOCK_TIMEOUT);

        AssistantStreamEvent.Done done = (AssistantStreamEvent.Done) events.get(events.size() - 1);
        assertEquals(AssistantService.GUEST_LIMIT_MESSAGE, done.reply());
        assertEquals("SIGNUP", done.action());
        verify(chatModel, never()).call(any(Prompt.class));
        verify(chatModel, never()).stream(any(Prompt.class));
        assertEquals(AssistantUsageOutcome.CHAT_GUEST_LIMIT, singleRecordedEntry().outcome());
    }

    @Test
    void eleventhAnsweredMessageOfSameGuestGetsFixedResponseWithoutModelCall() {
        GuestAssistantUsageRepository usageRepository = mock(GuestAssistantUsageRepository.class);
        AtomicInteger guestCount = new AtomicInteger();
        given(usageRepository.countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(any(), any(), any()))
                .willAnswer(invocation -> (long) guestCount.get());
        given(usageRepository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(any(), any(), any()))
                .willReturn(0L);
        given(usageRepository.save(any())).willAnswer(invocation -> {
            guestCount.incrementAndGet();
            return invocation.getArgument(0);
        });
        AssistantQuotaService realQuota = realQuotaService(usageRepository);
        AssistantService quotaServiceUnderTest = new AssistantService(
                gateway, replyGuard, resolver, knowledgeRetriever,
                new AssistantPromptAssembler(), new AssistantGlobalRateLimiter(100, 10000), memory,
                SYSTEM_PROMPT, true, MAX_MESSAGE_LENGTH, usageRecorder, userResolver, realQuota);
        given(chatModel.stream(any(Prompt.class))).willReturn(Flux.just(response("Réponse")));

        List<AssistantStreamEvent> lastEvents = List.of();
        for (int index = 1; index <= 11; index++) {
            lastEvents = quotaServiceUnderTest.stream(
                    "Question " + index, null, "11111111-1111-1111-1111-111111111111", "203.0.113.7")
                    .collectList().block(BLOCK_TIMEOUT);
        }

        AssistantStreamEvent.Done done = (AssistantStreamEvent.Done) lastEvents.get(lastEvents.size() - 1);
        assertEquals(AssistantService.GUEST_LIMIT_MESSAGE, done.reply());
        assertEquals("SIGNUP", done.action());
        verify(chatModel, times(10)).stream(any(Prompt.class));
    }

    @Test
    void providerFailureDoesNotConsumeChatQuota() {
        given(chatModel.stream(any(Prompt.class))).willReturn(Flux.error(new IllegalStateException("panne")));

        service.stream("Bonjour", null, "guest-1", "203.0.113.7").collectList().block(BLOCK_TIMEOUT);

        verify(quotaService, never()).recordChat(any(), any(), any());
        assertEquals(AssistantUsageOutcome.UNAVAILABLE, singleRecordedEntry().outcome());
    }

    @Test
    void connectedUserAtChatLimitGetsFixedResponseWithoutAction() {
        User user = mock(User.class);
        given(user.getId()).willReturn(7L);
        given(userResolver.currentAuthenticatedOrNull()).willReturn(Optional.of(user));
        given(quotaService.checkChat("guest-1", "203.0.113.7", 7L)).willReturn(QuotaStatus.USER_LIMIT);

        List<AssistantStreamEvent> events = service.stream("Bonjour", null, "guest-1", "203.0.113.7")
                .collectList().block(BLOCK_TIMEOUT);

        AssistantStreamEvent.Done done = (AssistantStreamEvent.Done) events.get(events.size() - 1);
        assertEquals(AssistantService.USER_LIMIT_MESSAGE, done.reply());
        assertEquals(null, done.action());
        verify(chatModel, never()).stream(any(Prompt.class));
        assertEquals(AssistantUsageOutcome.CHAT_USER_LIMIT, singleRecordedEntry().outcome());
    }

    private AssistantQuotaService realQuotaService(GuestAssistantUsageRepository repository) {
        return new AssistantQuotaService(
                repository,
                "test-secret",
                new org.springframework.mock.env.MockEnvironment(),
                3, Duration.ofDays(30), 10, Duration.ofHours(24), 3, Duration.ofHours(24),
                20, Duration.ofHours(24),
                10, Duration.ofHours(24), 30, Duration.ofHours(24), 10, Duration.ofHours(24),
                40, Duration.ofHours(24));
    }

    private static String joinedDeltas(List<AssistantStreamEvent> events) {
        StringBuilder text = new StringBuilder();
        for (AssistantStreamEvent event : events) {
            if (event instanceof AssistantStreamEvent.Delta delta) {
                text.append(delta.text());
            }
        }
        return text.toString();
    }

    private AssistantUsageEntry singleRecordedEntry() {
        ArgumentCaptor<AssistantUsageEntry> captor = ArgumentCaptor.forClass(AssistantUsageEntry.class);
        verify(usageRecorder).record(captor.capture());
        return captor.getValue();
    }

    private static ChatResponse response(String content) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
    }
}
