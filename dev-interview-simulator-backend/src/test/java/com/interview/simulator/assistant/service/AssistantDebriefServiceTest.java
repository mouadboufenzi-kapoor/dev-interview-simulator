package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatClientStep;
import com.interview.simulator.assistant.chat.ChatStreamPart;
import com.interview.simulator.assistant.debrief.SimulationDebrief;
import com.interview.simulator.assistant.debrief.SimulationDebriefRepository;
import com.interview.simulator.assistant.dto.AssistantStreamEvent;
import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.dto.PlacementLevel;
import com.interview.simulator.assistant.service.DebriefFallbackWriter.HireVerdict;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Tone;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Voice;
import com.interview.simulator.assistant.service.AssistantQuotaService.QuotaStatus;
import com.interview.simulator.assistant.usage.AssistantUsageEntry;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.dto.SimulationResultDTO;
import com.interview.simulator.simulation.dto.SimulationResultDTO.CompetencyResult;
import com.interview.simulator.simulation.dto.SimulationResultDTO.CompetencySource;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionStatus;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionSummaryDTO;
import com.interview.simulator.simulation.entity.Simulation;
import com.interview.simulator.simulation.entity.SimulationStatus;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.simulation.service.SimulationService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AssistantDebriefServiceTest {

    private static final Long SIMULATION_ID = 42L;
    private static final String CONVERSATION_ID = "22222222-2222-2222-2222-222222222222";
    private static final String STEP = "groq:openai/gpt-oss-120b";
    private static final String CLIENT_ADDRESS = "203.0.113.7";
    private static final Duration BLOCK_TIMEOUT = Duration.ofSeconds(5);
    private static final String EXPECTED_FALLBACK =
            "Si tu étais en face de moi demain, je te dirais qu'il te manque encore pas mal de choses "
                    + "avant de passer des entretiens. "
                    + "58 % en Développeur Junior (7/12). "
                    + "Tu laisses passer le chrono sur plusieurs questions : tranche plus vite quand tu hésites. "
                    + "Travaille Docker avec une simulation ciblée.";

    private Simulation simulation;
    private SimulationService simulationService;
    private SimulationRepository simulationRepository;
    private ProfileRepository profileRepository;
    private SimulationDebriefRepository debriefRepository;
    private ChatMemory memory;
    private AssistantChatGateway gateway;
    private AssistantUsageRecorder usageRecorder;
    private UserResolver userResolver;
    private AssistantQuotaService quotaService;
    private ChallengeRepository challengeRepository;
    private AssistantDebriefService service;

    @BeforeEach
    void setUp() {
        simulationService = mock(SimulationService.class);
        simulationRepository = mock(SimulationRepository.class);
        profileRepository = mock(ProfileRepository.class);
        debriefRepository = mock(SimulationDebriefRepository.class);
        gateway = mock(AssistantChatGateway.class);
        usageRecorder = mock(AssistantUsageRecorder.class);
        userResolver = mock(UserResolver.class);
        given(userResolver.currentAuthenticatedOrNull()).willReturn(Optional.empty());
        quotaService = mock(AssistantQuotaService.class);
        given(quotaService.checkDebrief(any(), any(), any())).willReturn(QuotaStatus.ALLOWED);
        challengeRepository = mock(ChallengeRepository.class);
        memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(10)
                .build();
        simulation = new Simulation();
        simulation.setStatus(SimulationStatus.COMPLETED);
        simulation.setPlacement(false);
        given(simulationRepository.findById(SIMULATION_ID)).willReturn(Optional.of(simulation));
        given(profileRepository.findById(1L)).willReturn(Optional.of(new Profile("DEVELOPER", "Développeur", null)));
        given(debriefRepository.findById(SIMULATION_ID)).willReturn(Optional.empty());
        service = newService(new AssistantRateLimiter(10, Duration.ofMinutes(1)),
                new AssistantGlobalRateLimiter(60, 2000));
    }

    @Test
    void nonCompletedSimulationReturnsConflictBeforeCacheLookup() {
        Simulation simulation = new Simulation();
        simulation.setStatus(SimulationStatus.IN_PROGRESS);
        given(simulationRepository.findById(SIMULATION_ID)).willReturn(Optional.of(simulation));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());

        ApiException exception = assertThrows(ApiException.class,
                () -> service.stream(SIMULATION_ID, null, null, null, CLIENT_ADDRESS, null, null));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals(AssistantDebriefService.NOT_COMPLETED_MESSAGE, exception.getMessage());
        verifyNoInteractions(debriefRepository, gateway);
    }

    @Test
    void cachedDebriefIsServedWithoutGatewayCall() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(debriefRepository.findById(SIMULATION_ID))
                .willReturn(Optional.of(new SimulationDebrief(SIMULATION_ID, "Débrief en cache", STEP)));

        List<AssistantStreamEvent> events = stream(null, null);

        assertEquals(2, events.size());
        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertEquals("Débrief en cache", done.reply());
        assertNotNull(done.nextStep());
        assertEquals(DebriefNextStep.KIND_TARGETED, done.nextStep().kind());
        assertEquals("Travailler Docker", done.nextStep().label());
        verifyNoInteractions(gateway);
        verify(debriefRepository, never()).save(any());
        List<Message> stored = memory.get(done.conversationId());
        assertEquals(2, stored.size());
        assertEquals("Débrief en cache", stored.get(1).getText());
    }

    @Test
    void invalidGuestTokenDoesNotGetCachedDebrief() {
        given(simulationService.getSimulationResult(SIMULATION_ID, "bad-token"))
                .willThrow(new ResourceNotFoundException("Simulation introuvable."));
        given(debriefRepository.findById(SIMULATION_ID))
                .willReturn(Optional.of(new SimulationDebrief(SIMULATION_ID, "Débrief en cache", STEP)));

        assertThrows(ResourceNotFoundException.class,
                () -> service.stream(SIMULATION_ID, null, "bad-token", null, CLIENT_ADDRESS, null, null));

        verify(debriefRepository, never()).findById(any());
        verifyNoInteractions(gateway);
    }

    @Test
    void otherUserDoesNotGetCachedDebrief() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null))
                .willThrow(new ResourceNotFoundException("Simulation introuvable."));
        given(debriefRepository.findById(SIMULATION_ID))
                .willReturn(Optional.of(new SimulationDebrief(SIMULATION_ID, "Débrief en cache", STEP)));

        assertThrows(ResourceNotFoundException.class,
                () -> service.stream(SIMULATION_ID, null, null, null, CLIENT_ADDRESS, null, null));

        verify(debriefRepository, never()).findById(any());
        verifyNoInteractions(gateway);
    }

    @Test
    void fewerThanThreeAnswersReturnsFixedMessageWithoutModelCall() {
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 4));
        given(simulationService.getSimulationResult(SIMULATION_ID, null))
                .willReturn(result(2, 2, 0, 10, categories, List.of()));

        List<AssistantStreamEvent> events = stream(null, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertEquals(AssistantDebriefService.TOO_FEW_ANSWERS_MESSAGE, done.reply());
        verifyNoInteractions(gateway);
        verify(debriefRepository, never()).save(any());
        assertTrue(memory.get(done.conversationId()).stream()
                .anyMatch(message -> AssistantDebriefService.TOO_FEW_ANSWERS_MESSAGE.equals(message.getText())));
    }

    @Test
    void dataSentToModelExcludesQuestionContentAndUserData() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("**Constat** honnête."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertTrue(data.contains("Profil : Développeur"));
        assertTrue(data.contains("Difficulté : Junior"));
        assertTrue(data.contains("Score : 58 %"));
        assertTrue(data.contains("Verdict d'embauche : je ne le prendrais pas encore"));
        assertTrue(data.indexOf("Verdict d'embauche") > data.indexOf("Score :"));
        DebriefVoiceSelector selector = new DebriefVoiceSelector();
        Tone tone = selector.toneFor(HireVerdict.NOT_YET);
        Voice voice = selector.select(SIMULATION_ID, null);
        assertTrue(data.contains("Ton imposé : " + tone.label() + " : " + tone.instruction()));
        assertTrue(data.contains("Voix : " + voice.label() + " — " + voice.description()));
        assertTrue(data.contains("Phrase d'ouverture suggérée : "
                + new DebriefOpenings().opening(voice, tone, SIMULATION_ID)));
        assertTrue(data.contains("Catégories : SQL : 4/4 ; Docker : 1/4"));
        assertTrue(data.contains("Catégories faibles : Docker"));
        assertTrue(data.contains("Hors temps : 2"));
        assertTrue(data.contains("Sans réponse : 3"));
        assertTrue(data.contains("Temps moyen par question : 10 s"));
        assertTrue(!data.contains("Énoncé secret"));
        assertTrue(!data.contains("Titre secret"));
        assertTrue(!data.contains("Contexte secret"));
        assertTrue(!data.contains("Option choisie secrète"));
        assertTrue(!data.contains("Bonne réponse secrète"));
        assertTrue(!data.contains("Explication secrète"));
        assertTrue(!data.contains("julie"));
        assertTrue(!data.contains("@"));
    }

    @Test
    void dataBlockIncludesAccuracyByQuestionDifficulty() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(mixedDifficultyResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertTrue(data.contains("Par difficulté des questions : Junior 3/3, Intermédiaire 1/3"));
        assertFalse(data.contains("Avancé"));
        assertFalse(data.contains("Énoncé secret"));
        assertFalse(data.contains("Bonne réponse secrète"));
    }

    @Test
    void dataBlockIncludesObservationsWithoutQuestionContent() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertTrue(data.contains("Observations (de la plus marquante à la moins marquante) :"));
        assertTrue(data.contains("- Chrono : 2 questions hors temps sur 12"));
        assertTrue(data.lines().filter(line -> line.startsWith("- ")).count() <= 3);
        assertFalse(data.contains("Énoncé secret"));
        assertFalse(data.contains("Option choisie secrète"));
        assertFalse(data.contains("Bonne réponse secrète"));
    }

    @Test
    void dataBlockHasNoObservationLineWhenNoSignalIsDetected() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(noSignalResult());
        List<Challenge> challenges = List.of(
                challenge(1L, 2), challenge(2L, 2), challenge(3L, 2), challenge(4L, 2));
        given(challengeRepository.findAllById(any())).willReturn(challenges);
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertFalse(data.contains("Observations"));
        assertTrue(data.contains("Par difficulté des questions : Junior 2/4"));
    }

    @Test
    void successCachesDebriefAndStoresConversationMemory() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("**Constat** honnête. "),
                        new ChatStreamPart.Delta("Action concrète."),
                        new ChatStreamPart.Completed(STEP, 0)));

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Start start = assertInstanceOf(AssistantStreamEvent.Start.class, events.get(0));
        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(events.size() - 1));
        assertEquals(start.conversationId(), done.conversationId());
        assertEquals("Constat honnête. Action concrète.", done.reply());
        ArgumentCaptor<SimulationDebrief> saved = ArgumentCaptor.forClass(SimulationDebrief.class);
        verify(debriefRepository).save(saved.capture());
        assertEquals(SIMULATION_ID, saved.getValue().getSimulationId());
        assertEquals("Constat honnête. Action concrète.", saved.getValue().getContent());
        assertEquals(STEP, saved.getValue().getProvider());
        List<Message> stored = memory.get(done.conversationId());
        assertEquals(2, stored.size());
        assertEquals(MessageType.USER, stored.get(0).getMessageType());
        assertEquals(AssistantDebriefService.DEBRIEF_USER_MESSAGE, stored.get(0).getText());
        assertEquals(MessageType.ASSISTANT, stored.get(1).getMessageType());
        assertEquals("Constat honnête. Action concrète.", stored.get(1).getText());
    }

    @Test
    void gatewayFailureReturnsFallbackDoneWithoutCacheAndStoresMemory() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.error(new IllegalStateException("panne")));

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        assertEquals(2, events.size());
        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertEquals(EXPECTED_FALLBACK, done.reply());
        assertNotNull(done.nextStep());
        assertTrue(done.reply().contains(done.nextStep().label().substring(done.nextStep().label().indexOf(' ') + 1)));
        verify(debriefRepository, never()).save(any());
        List<Message> stored = memory.get(done.conversationId());
        assertEquals(2, stored.size());
        assertEquals(EXPECTED_FALLBACK, stored.get(1).getText());
    }

    @Test
    void fallbackTextAnnouncesSameStepAsNextStepButton() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.error(new IllegalStateException("panne")));

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertNotNull(done.nextStep());
        assertTrue(done.reply().contains(done.nextStep().label().substring(done.nextStep().label().indexOf(' ') + 1)));
    }

    @Test
    void nextStepExcludesDebriefedQuestionsAndUsesSimulationProfile() {
        Profile simulationProfile = mock(Profile.class);
        given(simulationProfile.getId()).willReturn(99L);
        simulation.setProfile(simulationProfile);
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(events.size() - 1));
        assertNotNull(done.nextStep());
        assertEquals(99L, done.nextStep().simulation().profileId());
        assertEquals(Set.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L, 12L),
                done.nextStep().simulation().excludeChallengeIds());
    }

    @Test
    void limitReachedReturnsFallbackWithoutModelCallAndWithoutCache() {
        AssistantDebriefService limited = newService(
                new AssistantRateLimiter(10, Duration.ofMinutes(1)),
                new AssistantGlobalRateLimiter(0, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());

        List<AssistantStreamEvent> events = limited.stream(
                        SIMULATION_ID, CONVERSATION_ID, null, null, CLIENT_ADDRESS, null, null)
                .collectList().block(BLOCK_TIMEOUT);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertEquals(EXPECTED_FALLBACK, done.reply());
        verifyNoInteractions(gateway);
        verify(debriefRepository, never()).save(any());
        assertEquals(EXPECTED_FALLBACK, memory.get(done.conversationId()).get(1).getText());
    }

    @Test
    void guardRefusalReturnsFallbackWithoutCache() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("```java\nint x = 1;\n```"),
                        new ChatStreamPart.Completed(STEP, 0)));

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(events.size() - 1));
        assertEquals(EXPECTED_FALLBACK, done.reply());
        verify(debriefRepository, never()).save(any());
        assertEquals(EXPECTED_FALLBACK, memory.get(done.conversationId()).get(1).getText());
    }

    @Test
    void emptyModelReplyReturnsFallbackWithoutCache() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(new ChatStreamPart.Completed(STEP, 0)));

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertEquals(EXPECTED_FALLBACK, done.reply());
        verify(debriefRepository, never()).save(any());
        assertEquals(EXPECTED_FALLBACK, memory.get(done.conversationId()).get(1).getText());
    }

    @Test
    void truncatedModelReplyReplacesPartialTextWithFallbackWithoutCache() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.concat(
                        Flux.just(new ChatStreamPart.Delta("Début tronqué")),
                        Flux.error(new ChatClientStep.TruncatedReplyException())));

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(events.size() - 1));
        assertEquals(EXPECTED_FALLBACK, done.reply());
        verify(debriefRepository, never()).save(any());
        assertEquals(EXPECTED_FALLBACK, memory.get(done.conversationId()).get(1).getText());
    }

    @Test
    void guestDoesNotGetComparisonEvenWhenOtherGuestSimulationsExist() {
        simulation.setCompletedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        Simulation previous = mock(Simulation.class);
        given(previous.getId()).willReturn(41L);
        given(simulationRepository.findPreviousCompletedSimulation(
                anyString(), anyLong(), any(), anyBoolean(), any(), anyLong(), any(), any()))
                .willReturn(List.of(previous));
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        verify(simulationRepository, never()).findPreviousCompletedSimulation(
                anyString(), anyLong(), any(), anyBoolean(), any(), anyLong(), any(), any());
        verify(simulationService, never()).getSimulationResult(41L, null);
    }

    @Test
    void connectedUserGetsComparisonWithPreviousSimulation() {
        authenticate("alice");
        simulation.setCompletedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        Simulation previous = mock(Simulation.class);
        given(previous.getId()).willReturn(41L);
        given(simulationRepository.findPreviousCompletedSimulation(
                eq("alice"), eq(1L), eq(DifficultyLevel.JUNIOR), eq(false),
                eq(SimulationStatus.COMPLETED), eq(SIMULATION_ID), eq(simulation.getCompletedAt()),
                any(Pageable.class)))
                .willReturn(List.of(previous));
        given(simulationService.getSimulationResult(41L, null)).willReturn(previousResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertTrue(data.contains("Simulation précédente - score : 45 %"));
        assertTrue(data.contains("SQL : 2/4 → 4/4"));
        assertTrue(data.contains("Docker : 3/4 → 1/4"));
        assertFalse(data.contains("Kubernetes"));
    }

    @Test
    void comparisonQueryFiltersSameProfileDifficultyTypeAndEarlierCompletion() {
        authenticate("alice");
        simulation.setCompletedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(simulationRepository.findPreviousCompletedSimulation(
                eq("alice"), eq(1L), eq(DifficultyLevel.JUNIOR), eq(false),
                eq(SimulationStatus.COMPLETED), eq(SIMULATION_ID), eq(simulation.getCompletedAt()),
                any(Pageable.class)))
                .willReturn(List.of());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertTrue(data.contains("Simulation précédente : aucune"));
        assertFalse(data.contains("Simulation précédente - score"));
    }

    @Test
    void nextPlacementLevelIsIgnoredOutsidePlacementTest() {
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null, PlacementLevel.JUNIOR, DifficultyLevel.ADVANCED);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertTrue(data.contains("Test de niveau : non"));
        assertTrue(data.contains("Niveau estimé : Junior"));
        assertTrue(data.contains("Niveau suivant proposé : aucun"));
        assertFalse(data.contains("Niveau suivant proposé : Avancé"));
    }

    @Test
    void placementLevelsAndComparisonAppearInDataBlockWithoutQuestionContent() {
        authenticate("alice");
        simulation.setPlacement(true);
        simulation.setCompletedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        Simulation previous = mock(Simulation.class);
        given(previous.getId()).willReturn(41L);
        given(simulationRepository.findPreviousCompletedSimulation(
                eq("alice"), eq(1L), eq(DifficultyLevel.JUNIOR), eq(true),
                eq(SimulationStatus.COMPLETED), eq(SIMULATION_ID), eq(simulation.getCompletedAt()),
                any(Pageable.class)))
                .willReturn(List.of(previous));
        given(simulationService.getSimulationResult(41L, null)).willReturn(previousResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null, PlacementLevel.ADVANCED_TO_CONFIRM, DifficultyLevel.INTERMEDIATE);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        String data = dataCaptor.getValue();
        assertTrue(data.contains("Test de niveau : oui"));
        assertTrue(data.contains("Niveau estimé : Avancé à confirmer"));
        assertTrue(data.contains("Niveau suivant proposé : Intermédiaire"));
        assertTrue(data.contains("Simulation précédente - score : 45 %"));
        assertTrue(data.contains("SQL : 2/4 → 4/4"));
        assertFalse(data.contains("Énoncé secret"));
        assertFalse(data.contains("Option choisie secrète"));
        assertFalse(data.contains("Bonne réponse secrète"));
        assertFalse(data.contains("julie"));
        assertFalse(data.contains("@"));
    }

    @Test
    void connectedUserGetsProfileHistoryAcrossTypesAndDifficulties() {
        authenticate("alice");
        simulation.setCompletedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(simulationRepository.countPreviousCompletedSimulations(
                eq("alice"), eq(1L), eq(SimulationStatus.COMPLETED), eq(SIMULATION_ID),
                eq(simulation.getCompletedAt())))
                .willReturn(1L);
        Simulation last = mock(Simulation.class);
        given(last.getId()).willReturn(40L);
        given(last.isPlacement()).willReturn(true);
        given(last.getDifficulty()).willReturn(DifficultyLevel.INTERMEDIATE);
        given(simulationRepository.findPreviousCompletedSimulations(
                eq("alice"), eq(1L), eq(SimulationStatus.COMPLETED), eq(SIMULATION_ID),
                eq(simulation.getCompletedAt()), any(Pageable.class)))
                .willReturn(List.of(last));
        given(simulationService.getSimulationResult(40L, null)).willReturn(mixedDifficultyResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        assertTrue(dataCaptor.getValue().contains(
                "Historique sur ce profil : 1 simulation avant celle-ci ; la dernière : test de niveau, Intermédiaire, 67 %"));
    }

    @Test
    void guestDoesNotGetProfileHistoryOrHistoryQuery() {
        simulation.setCompletedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        verify(simulationRepository, never()).countPreviousCompletedSimulations(
                anyString(), anyLong(), any(), anyLong(), any());
        verify(simulationRepository, never()).findPreviousCompletedSimulations(
                anyString(), anyLong(), any(), anyLong(), any(), any());
        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        assertFalse(dataCaptor.getValue().contains("Historique sur ce profil"));
    }

    @Test
    void profileHistoryQueryFiltersSameProfileAndEarlierCompletion() {
        authenticate("alice");
        simulation.setCompletedAt(LocalDateTime.of(2026, 1, 10, 12, 0));
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        verify(simulationRepository).countPreviousCompletedSimulations(
                eq("alice"), eq(1L), eq(SimulationStatus.COMPLETED), eq(SIMULATION_ID),
                eq(simulation.getCompletedAt()));
        verify(simulationRepository, never()).findPreviousCompletedSimulations(
                anyString(), anyLong(), any(), anyLong(), any(), any());
        ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
        verify(gateway).stream(anyString(), anyList(), dataCaptor.capture());
        assertFalse(dataCaptor.getValue().contains("Historique sur ce profil"));
    }

    @Test
    void debriefIgnoresConversationHistoryEvenWhenMemoryHasMessages() {
        for (int index = 1; index <= 5; index++) {
            memory.add(CONVERSATION_ID, List.of(
                    new UserMessage("Question " + index),
                    new AssistantMessage("Réponse " + index)));
        }
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());
        given(gateway.stream(anyString(), anyList(), anyString()))
                .willReturn(Flux.just(
                        new ChatStreamPart.Delta("Constat."),
                        new ChatStreamPart.Completed(STEP, 0)));

        stream(CONVERSATION_ID, null);

        ArgumentCaptor<List<Message>> historyCaptor = ArgumentCaptor.forClass(List.class);
        verify(gateway).stream(anyString(), historyCaptor.capture(), anyString());
        assertTrue(historyCaptor.getValue().isEmpty());
    }

    @Test
    void guestQuotaReachedReturnsFixedTeaserWithSignupActionWithoutModelCall() {
        given(quotaService.checkDebrief(null, CLIENT_ADDRESS, null)).willReturn(QuotaStatus.GUEST_LIMIT);
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertEquals(AssistantDebriefService.GUEST_QUOTA_MESSAGE, done.reply());
        assertEquals("SIGNUP", done.action());
        assertNull(done.nextStep());
        verifyNoInteractions(gateway);
        verify(debriefRepository, never()).save(any());
        ArgumentCaptor<AssistantUsageEntry> usageCaptor = ArgumentCaptor.forClass(AssistantUsageEntry.class);
        verify(usageRecorder).record(usageCaptor.capture());
        assertEquals(AssistantUsageOutcome.DEBRIEF_GUEST_LIMIT, usageCaptor.getValue().outcome());
    }

    @Test
    void connectedUserQuotaReachedReturnsFallbackWithoutModelCall() {
        User user = mock(User.class);
        given(user.getUsername()).willReturn("alice");
        given(user.getId()).willReturn(7L);
        given(userResolver.currentAuthenticatedOrNull()).willReturn(Optional.of(user));
        given(quotaService.checkDebrief(null, CLIENT_ADDRESS, 7L)).willReturn(QuotaStatus.USER_LIMIT);
        given(simulationService.getSimulationResult(SIMULATION_ID, null)).willReturn(standardResult());

        List<AssistantStreamEvent> events = stream(CONVERSATION_ID, null);

        AssistantStreamEvent.Done done = assertInstanceOf(AssistantStreamEvent.Done.class, events.get(1));
        assertEquals(EXPECTED_FALLBACK, done.reply());
        verifyNoInteractions(gateway);
        verify(debriefRepository, never()).save(any());
        ArgumentCaptor<AssistantUsageEntry> usageCaptor = ArgumentCaptor.forClass(AssistantUsageEntry.class);
        verify(usageRecorder).record(usageCaptor.capture());
        assertEquals(AssistantUsageOutcome.DEBRIEF_USER_LIMIT, usageCaptor.getValue().outcome());
    }

    private Challenge challenge(long id, int estimatedTimeSeconds) {
        Challenge challenge = mock(Challenge.class);
        given(challenge.getId()).willReturn(id);
        given(challenge.getEstimatedTimeSeconds()).willReturn(estimatedTimeSeconds);
        return challenge;
    }

    private SimulationResultDTO noSignalResult() {
        List<QuestionSummaryDTO> questions = List.of(
                question(1L, true, DifficultyLevel.JUNIOR),
                question(2L, true, DifficultyLevel.JUNIOR),
                question(3L, false, DifficultyLevel.JUNIOR),
                question(4L, false, DifficultyLevel.JUNIOR));
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 2, 4));
        return new SimulationResultDTO(
                SIMULATION_ID,
                2,
                4,
                50.0,
                4L,
                4,
                4,
                com.interview.simulator.challenge.entity.ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR,
                1L,
                CompetencySource.CATEGORY,
                categories,
                List.of(),
                List.of(),
                categories,
                List.of(),
                questions);
    }

    private void authenticate(String username) {
        User user = mock(User.class);
        given(user.getUsername()).willReturn(username);
        given(userResolver.currentAuthenticatedOrNull()).willReturn(Optional.of(user));
    }

    private SimulationResultDTO previousResult() {
        List<CompetencyResult> categories = List.of(
                new CompetencyResult(2L, "SQL", 2, 4),
                new CompetencyResult(1L, "Docker", 3, 4),
                new CompetencyResult(3L, "Kubernetes", 0, 3));
        return result(5, 11, 0, 0, categories, List.of());
    }

    private List<AssistantStreamEvent> stream(String conversationId, String guestToken) {
        return stream(conversationId, guestToken, null, null);
    }

    private List<AssistantStreamEvent> stream(
            String conversationId,
            String guestToken,
            PlacementLevel estimatedLevel,
            DifficultyLevel nextPlacementLevel) {
        return service.stream(
                        SIMULATION_ID, conversationId, guestToken, null, CLIENT_ADDRESS,
                        estimatedLevel, nextPlacementLevel)
                .collectList()
                .block(BLOCK_TIMEOUT);
    }

    private AssistantDebriefService newService(
            AssistantRateLimiter rateLimiter, AssistantGlobalRateLimiter globalRateLimiter) {
        return new AssistantDebriefService(
                simulationService,
                simulationRepository,
                profileRepository,
                debriefRepository,
                new AssistantConversationResolver(memory),
                gateway,
                new AssistantReplyGuard(),
                rateLimiter,
                globalRateLimiter,
                memory,
                usageRecorder,
                userResolver,
                new DebriefFallbackWriter(new DebriefVoiceSelector(), new DebriefOpenings()),
                new DebriefVoiceSelector(),
                new DebriefOpenings(),
                quotaService,
                challengeRepository,
                new DebriefSignals(),
                new ClassPathResource("prompts/assistant-debrief.st"));
    }

    private SimulationResultDTO mixedDifficultyResult() {
        List<QuestionSummaryDTO> questions = List.of(
                question(1L, true, DifficultyLevel.JUNIOR),
                question(2L, true, DifficultyLevel.JUNIOR),
                question(3L, true, DifficultyLevel.JUNIOR),
                question(4L, true, DifficultyLevel.INTERMEDIATE),
                question(5L, false, DifficultyLevel.INTERMEDIATE),
                question(6L, false, DifficultyLevel.INTERMEDIATE));
        List<CompetencyResult> categories = List.of(new CompetencyResult(2L, "SQL", 4, 6));
        return new SimulationResultDTO(
                SIMULATION_ID,
                4,
                6,
                66.67,
                120L,
                6,
                4,
                com.interview.simulator.challenge.entity.ChallengeType.SITUATIONAL_QCM,
                DifficultyLevel.JUNIOR,
                1L,
                CompetencySource.CATEGORY,
                categories,
                List.of(),
                List.of(),
                categories,
                List.of(),
                questions);
    }

    private QuestionSummaryDTO question(long id, boolean correct, DifficultyLevel difficulty) {
        return new QuestionSummaryDTO(
                id,
                "Titre secret",
                "Contexte secret",
                "Énoncé secret",
                "Option choisie secrète",
                "Bonne réponse secrète",
                correct,
                QuestionStatus.ANSWERED,
                "Explication secrète",
                1,
                1000L,
                List.of("Docker"),
                List.of("Debugging"),
                difficulty);
    }

    private SimulationResultDTO standardResult() {
        List<CompetencyResult> categories = List.of(
                new CompetencyResult(2L, "SQL", 4, 4),
                new CompetencyResult(1L, "Docker", 1, 4));
        List<CompetencyResult> weakCategories = List.of(new CompetencyResult(1L, "Docker", 1, 4));
        return result(7, 7, 2, 3, categories, weakCategories);
    }

    private SimulationResultDTO result(
            int correct,
            int answered,
            int timedOut,
            int unanswered,
            List<CompetencyResult> categories,
            List<CompetencyResult> weakCategories) {
        int total = answered + timedOut + unanswered;
        List<QuestionSummaryDTO> questions = new ArrayList<>();
        for (int index = 0; index < total; index++) {
            QuestionStatus status = index < answered
                    ? QuestionStatus.ANSWERED
                    : index < answered + timedOut ? QuestionStatus.TIMED_OUT : QuestionStatus.UNANSWERED;
            questions.add(new QuestionSummaryDTO(
                    (long) index + 1,
                    "Titre secret",
                    "Contexte secret",
                    "Énoncé secret",
                    "Option choisie secrète",
                    "Bonne réponse secrète",
                    index < correct,
                    status,
                    "Explication secrète",
                    1,
                    1000L,
                    List.of("Docker"),
                    List.of("Debugging"),
                    com.interview.simulator.challenge.entity.DifficultyLevel.JUNIOR));
        }
        double percentage = total == 0 ? 0.0 : Math.round(correct * 10000.0 / total) / 100.0;
        return new SimulationResultDTO(
                SIMULATION_ID,
                correct,
                total,
                percentage,
                120L,
                total,
                correct,
                com.interview.simulator.challenge.entity.ChallengeType.SITUATIONAL_QCM,
                com.interview.simulator.challenge.entity.DifficultyLevel.JUNIOR,
                1L,
                CompetencySource.CATEGORY,
                categories,
                weakCategories,
                List.of(),
                categories,
                List.of(),
                questions);
    }
}
