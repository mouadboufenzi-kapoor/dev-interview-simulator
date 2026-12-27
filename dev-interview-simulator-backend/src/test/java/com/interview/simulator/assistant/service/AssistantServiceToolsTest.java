package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatClientStep;
import com.interview.simulator.assistant.chat.ChatProvider;
import com.interview.simulator.assistant.chat.ChatStreamPart;
import com.interview.simulator.assistant.dto.AssistantStreamEvent;
import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.dto.DebriefNextStep.NextSimulation;
import com.interview.simulator.assistant.rag.KnowledgeRetriever;
import com.interview.simulator.assistant.service.AssistantQuotaService.QuotaStatus;
import com.interview.simulator.assistant.tools.LaboboCatalogueTools;
import com.interview.simulator.assistant.tools.LaboboCoachTools;
import com.interview.simulator.assistant.tools.LaboboFlashQuiz;
import com.interview.simulator.assistant.tools.LaboboToolData;
import com.interview.simulator.assistant.tools.LaboboToolSession;
import com.interview.simulator.assistant.tools.LaboboToolsFactory;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.core.io.ClassPathResource;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AssistantServiceToolsTest {

    private static final DebriefNextStep STEP = new DebriefNextStep(DebriefNextStep.KIND_SUGGESTED,
            "Lancer JPA en Junior", new NextSimulation(ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR,
            1L, Set.of(7L), Set.of(), Set.of()));

    private AssistantChatGateway gateway;
    private LaboboToolData data;
    private UserResolver userResolver;
    private LaboboFlashQuiz quiz;
    private AssistantService service;

    @BeforeEach
    void setUp() {
        gateway = mock(AssistantChatGateway.class);
        data = mock(LaboboToolData.class);
        quiz = mock(LaboboFlashQuiz.class);
        given(quiz.answerDirectly(any(), any())).willReturn(Optional.empty());
        userResolver = mock(UserResolver.class);
        given(userResolver.currentAuthenticatedOrNull()).willReturn(Optional.empty());
        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        given(retriever.retrieve(any(), any())).willReturn(List.of());
        AssistantQuotaService quota = mock(AssistantQuotaService.class);
        given(quota.checkChat(any(), any(), any())).willReturn(QuotaStatus.ALLOWED);
        ChatMemory memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(10)
                .build();
        service = new AssistantService(gateway, new AssistantReplyGuard(),
                new AssistantConversationResolver(memory), retriever, new AssistantPromptAssembler(),
                new AssistantGlobalRateLimiter(60, 2000), memory,
                new ClassPathResource("prompts/assistant-system.st"), true, 500,
                mock(AssistantUsageRecorder.class), userResolver, quota, new LaboboToolsFactory(data, quiz, true));
    }

    @Test
    void suggestionFromAToolBecomesTheButtonOfTheReply() {
        User user = mock(User.class);
        given(user.getId()).willReturn(42L);
        given(userResolver.currentAuthenticatedOrNull()).willReturn(Optional.of(user));
        given(data.weakCategories(42L)).willReturn("DEVELOPER · JPA : 38 %");
        given(data.suggestion(42L, "DEVELOPER", "JPA", null)).willReturn(Optional.of(STEP));
        given(gateway.stream(anyString(), anyList(), anyString(), anyList())).willAnswer(invocation -> {
            List<Object> tools = invocation.getArgument(3);
            tools.stream().filter(LaboboCoachTools.class::isInstance).map(LaboboCoachTools.class::cast)
                    .findFirst().orElseThrow().myWeakPoints();
            tools.stream().filter(LaboboCatalogueTools.class::isInstance).map(LaboboCatalogueTools.class::cast)
                    .findFirst().orElseThrow().suggestSimulation("DEVELOPER", "JPA", null);
            return Flux.just(new ChatStreamPart.Delta("Ton point faible, c'est JPA."),
                    new ChatStreamPart.Completed("groq", 0));
        });

        List<AssistantStreamEvent> events = service.stream("Je bosse quoi ?", null)
                .collectList().block(Duration.ofSeconds(5));

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class,
                events.get(events.size() - 1));
        assertEquals("Ton point faible, c'est JPA.", done.reply());
        assertEquals(STEP, done.nextStep());
        verify(data).weakCategories(42L);
    }

    @Test
    void guestToolsAreBoundToNoUserAndReplyHasNoButton() {
        given(gateway.stream(anyString(), anyList(), anyString(), anyList())).willAnswer(invocation -> {
            List<Object> tools = invocation.getArgument(3);
            assertTrue(tools.stream().noneMatch(LaboboCoachTools.class::isInstance));
            return Flux.just(new ChatStreamPart.Delta("Crée un compte pour suivre ta progression."),
                    new ChatStreamPart.Completed("groq", 0));
        });

        List<AssistantStreamEvent> events = service.stream("Mon niveau ?", null)
                .collectList().block(Duration.ofSeconds(5));

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class,
                events.get(events.size() - 1));
        assertNull(done.nextStep());
    }

    @Test
    void buttonClaimsAreRemovedWhenNoButtonWasPrepared() {
        String reply = AssistantService.withoutButtonClaims(
                "Docker se travaille vite. Je t'ai préparé une simulation Docker, le bouton est juste en dessous 👇 "
                        + "Commence par les volumes.");

        assertEquals("Docker se travaille vite. Commence par les volumes.", reply);
        assertEquals("C'est un pilier du DevOps.", AssistantService.withoutButtonClaims(
                "C'est un pilier du DevOps. Voici ta simulation Docker en Junior, prête à lancer 👇"));
        assertEquals("Voici ta simulation SQL en Junior 👇", AssistantService.withoutToolEcho(
                "Voici ta simulation SQL en Junior 👇  \nBouton prêt"));
        assertEquals("Clique sur le bouton Commencer de la page.",
                AssistantService.withoutButtonClaims("Clique sur le bouton Commencer de la page."));
    }

    @Test
    void pendingFlashAnswerIsServedWithoutCallingTheModel() {
        given(quiz.answerDirectly(any(), org.mockito.ArgumentMatchers.eq("D")))
                .willReturn(Optional.of("❌ Raté : tu as choisi D) Redémarrer"));

        List<AssistantStreamEvent> events = service.stream("D", null).collectList().block(Duration.ofSeconds(5));

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class,
                events.get(events.size() - 1));
        assertEquals("❌ Raté : tu as choisi D) Redémarrer", done.reply());
        org.mockito.Mockito.verifyNoInteractions(gateway);
    }

    @Test
    void chatStepSendsTheToolDefinitionsToTheModel() {
        ChatModel model = mock(ChatModel.class);
        given(model.getDefaultOptions()).willReturn(ToolCallingChatOptions.builder().build());
        given(model.stream(any(Prompt.class))).willReturn(Flux.just(
                new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))))));
        ChatClientStep step = new ChatClientStep(ChatProvider.OLLAMA, "ollama", ChatClient.builder(model).build());

        step.stream("système", List.of(), "Salut",
                        List.of(new LaboboCatalogueTools(new LaboboToolSession(null, "conv"), data)))
                .collectList().block(Duration.ofSeconds(5));

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        ToolCallingChatOptions options = assertInstanceOf(ToolCallingChatOptions.class, prompt.getValue().getOptions());
        assertEquals(Set.of("catalogue", "proposer_test_niveau", "proposer_simulation"),
                Set.copyOf(options.getToolCallbacks().stream()
                        .map(callback -> callback.getToolDefinition().name()).toList()));
    }
}
