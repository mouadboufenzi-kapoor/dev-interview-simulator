package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.chat.AssistantChatGateway;
import com.interview.simulator.assistant.chat.ChatStreamPart;
import com.interview.simulator.assistant.chat.ThinkBlockStreamFilter;
import com.interview.simulator.assistant.debrief.SimulationDebrief;
import com.interview.simulator.assistant.debrief.SimulationDebriefRepository;
import com.interview.simulator.assistant.dto.AssistantStreamEvent;
import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.dto.PlacementLevel;
import com.interview.simulator.assistant.service.AssistantConversationResolver.Conversation;
import com.interview.simulator.assistant.service.AssistantQuotaService.QuotaStatus;
import com.interview.simulator.assistant.service.AssistantReplyGuard.GuardStatus;
import com.interview.simulator.assistant.service.AssistantReplyGuard.GuardedReply;
import com.interview.simulator.assistant.service.DebriefFallbackWriter.Comparison;
import com.interview.simulator.assistant.service.DebriefFallbackWriter.CompetencyComparison;
import com.interview.simulator.assistant.service.DebriefFallbackWriter.DebriefFacts;
import com.interview.simulator.assistant.service.DebriefFallbackWriter.DifficultyBreakdown;
import com.interview.simulator.assistant.service.DebriefFallbackWriter.HireVerdict;
import com.interview.simulator.assistant.service.DebriefFallbackWriter.ProfileHistory;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Tone;
import com.interview.simulator.assistant.service.DebriefVoiceSelector.Voice;
import com.interview.simulator.assistant.service.DebriefSignals.Observation;
import com.interview.simulator.assistant.usage.AssistantUsageEntry;
import com.interview.simulator.assistant.usage.AssistantUsageOutcome;
import com.interview.simulator.assistant.usage.AssistantUsageRecorder;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.RateLimitExceededException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.dto.SimulationResultDTO;
import com.interview.simulator.simulation.dto.SimulationResultDTO.CompetencyResult;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionStatus;
import com.interview.simulator.simulation.dto.SimulationResultDTO.QuestionSummaryDTO;
import com.interview.simulator.simulation.entity.Simulation;
import com.interview.simulator.simulation.entity.SimulationStatus;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.simulation.service.SimulationService;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.service.UserResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

@Service
public class AssistantDebriefService {

    public static final String TOO_FEW_ANSWERS_MESSAGE =
            "Tu as répondu à trop peu de questions pour que je te dise quelque chose d'utile. "
                    + "Fais une simulation complète et je te donne un vrai retour.";

    public static final String DEBRIEF_USER_MESSAGE = "Donne-moi le débrief de ma simulation.";
    static final String NOT_COMPLETED_MESSAGE = "Le débrief n'est disponible que pour une simulation terminée.";
    static final String GUEST_QUOTA_MESSAGE =
            "Bon, je t'ai déjà donné 3 verdicts gratuits 😄 Pour que je continue à te juger "
                    + "(avec bienveillance) après chaque test, crée ton compte : 10 secondes, "
                    + "et en bonus je suivrai ta progression.";

    private static final Logger log = LoggerFactory.getLogger(AssistantDebriefService.class);
    private static final int MIN_ANSWERED_QUESTIONS = 3;
    private static final String UNKNOWN_PROFILE = "Profil non précisé";
    private static final String NONE = "aucune";
    private static final String SEPARATOR = " ; ";
    private static final String DIFFICULTY_SEPARATOR = ", ";

    private final SimulationService simulationService;
    private final SimulationRepository simulationRepository;
    private final ProfileRepository profileRepository;
    private final SimulationDebriefRepository debriefRepository;
    private final AssistantConversationResolver conversationResolver;
    private final AssistantChatGateway debriefGateway;
    private final AssistantReplyGuard replyGuard;
    private final AssistantRateLimiter rateLimiter;
    private final AssistantGlobalRateLimiter globalRateLimiter;
    private final ChatMemory chatMemory;
    private final AssistantUsageRecorder usageRecorder;
    private final UserResolver userResolver;
    private final DebriefFallbackWriter fallbackWriter;
    private final DebriefVoiceSelector voiceSelector;
    private final DebriefOpenings debriefOpenings;
    private final AssistantQuotaService quotaService;
    private final ChallengeRepository challengeRepository;
    private final DebriefSignals debriefSignals;
    private final String debriefPrompt;

    public AssistantDebriefService(
            SimulationService simulationService,
            SimulationRepository simulationRepository,
            ProfileRepository profileRepository,
            SimulationDebriefRepository debriefRepository,
            AssistantConversationResolver conversationResolver,
            @Qualifier("assistantDebriefChatGateway") AssistantChatGateway debriefGateway,
            AssistantReplyGuard replyGuard,
            AssistantRateLimiter rateLimiter,
            AssistantGlobalRateLimiter globalRateLimiter,
            ChatMemory chatMemory,
            AssistantUsageRecorder usageRecorder,
            UserResolver userResolver,
            DebriefFallbackWriter fallbackWriter,
            DebriefVoiceSelector voiceSelector,
            DebriefOpenings debriefOpenings,
            AssistantQuotaService quotaService,
            ChallengeRepository challengeRepository,
            DebriefSignals debriefSignals,
            @Value("classpath:prompts/assistant-debrief.st") Resource debriefPromptResource) {
        this.simulationService = simulationService;
        this.simulationRepository = simulationRepository;
        this.profileRepository = profileRepository;
        this.debriefRepository = debriefRepository;
        this.conversationResolver = conversationResolver;
        this.debriefGateway = debriefGateway;
        this.replyGuard = replyGuard;
        this.rateLimiter = rateLimiter;
        this.globalRateLimiter = globalRateLimiter;
        this.chatMemory = chatMemory;
        this.usageRecorder = usageRecorder;
        this.userResolver = userResolver;
        this.fallbackWriter = fallbackWriter;
        this.voiceSelector = voiceSelector;
        this.debriefOpenings = debriefOpenings;
        this.quotaService = quotaService;
        this.challengeRepository = challengeRepository;
        this.debriefSignals = debriefSignals;
        this.debriefPrompt = loadPrompt(debriefPromptResource);
    }

    public Flux<AssistantStreamEvent> stream(
            Long simulationId,
            String conversationId,
            String guestAccessToken,
            String guestId,
            String clientAddress,
            PlacementLevel estimatedLevel,
            DifficultyLevel nextPlacementLevel) {
        long startNanos = System.nanoTime();
        Optional<User> authenticatedUser = userResolver.currentAuthenticatedOrNull();
        boolean authenticated = authenticatedUser.isPresent();
        Long userId = authenticatedUser.map(User::getId).orElse(null);
        SimulationResultDTO result = simulationService.getSimulationResult(simulationId, guestAccessToken);
        Simulation simulation = simulationRepository.findById(simulationId)
                .orElseThrow(() -> new ResourceNotFoundException("Simulation introuvable."));
        if (simulation.getStatus() != SimulationStatus.COMPLETED) {
            throw new ApiException(HttpStatus.CONFLICT, NOT_COMPLETED_MESSAGE);
        }
        Conversation conversation = conversationResolver.resolve(conversationId);
        boolean placement = simulation.isPlacement();
        String profileName = profileName(result);
        DifficultyLevel effectiveNextLevel = placement ? nextPlacementLevel : null;
        DebriefFacts baseFacts = buildFacts(
                result, simulation, simulationId, profileName, placement, estimatedLevel, effectiveNextLevel,
                null, null);
        Optional<SimulationDebrief> cached = debriefRepository.findById(simulationId);
        if (cached.isPresent()) {
            return immediateReply(conversation, cached.get().getContent(),
                    AssistantUsageOutcome.DEBRIEF_CACHED, authenticated, startNanos, null,
                    fallbackWriter.nextStep(baseFacts));
        }
        if (baseFacts.answeredQuestions() < MIN_ANSWERED_QUESTIONS) {
            return immediateReply(conversation, TOO_FEW_ANSWERS_MESSAGE,
                    AssistantUsageOutcome.DEBRIEF_TOO_FEW, authenticated, startNanos, null, null);
        }
        Comparison comparison = buildComparison(simulationId, simulation, result, authenticatedUser);
        ProfileHistory profileHistory = buildProfileHistory(simulationId, simulation, result, authenticatedUser);
        DebriefFacts facts = comparison == null && profileHistory == null
                ? baseFacts
                : buildFacts(result, simulation, simulationId, profileName, placement, estimatedLevel,
                        effectiveNextLevel, comparison, profileHistory);
        QuotaStatus quota = quotaService.checkDebrief(guestId, clientAddress, userId);
        if (quota == QuotaStatus.GUEST_LIMIT) {
            return immediateReply(conversation, GUEST_QUOTA_MESSAGE,
                    AssistantUsageOutcome.DEBRIEF_GUEST_LIMIT, authenticated, startNanos,
                    AssistantStreamEvent.ACTION_SIGNUP, null);
        }
        if (quota == QuotaStatus.USER_LIMIT) {
            return fallbackOnly(conversation, facts, authenticated, startNanos,
                    AssistantUsageOutcome.DEBRIEF_USER_LIMIT);
        }
        if (limitReached(clientAddress)) {
            return fallbackOnly(conversation, facts, authenticated, startNanos,
                    AssistantUsageOutcome.DEBRIEF_FALLBACK);
        }
        return generate(simulationId, conversation, facts, authenticated, startNanos,
                guestId, clientAddress, userId);
    }

    private boolean limitReached(String clientAddress) {
        try {
            rateLimiter.check(clientAddress);
            globalRateLimiter.check();
            return false;
        } catch (RateLimitExceededException exception) {
            return true;
        }
    }

    private Flux<AssistantStreamEvent> immediateReply(
            Conversation conversation,
            String text,
            AssistantUsageOutcome outcome,
            boolean authenticated,
            long startNanos,
            String action,
            DebriefNextStep nextStep) {
        remember(conversation.id(), text);
        recordUsage(conversation, outcome, null, 0, authenticated, startNanos);
        return replies(conversation.id(), text, action, nextStep);
    }

    private Flux<AssistantStreamEvent> fallbackOnly(
            Conversation conversation,
            DebriefFacts facts,
            boolean authenticated,
            long startNanos,
            AssistantUsageOutcome outcome) {
        String text = fallbackWriter.write(facts);
        remember(conversation.id(), text);
        recordUsage(conversation, outcome, null, 0, authenticated, startNanos);
        return replies(conversation.id(), text, null, fallbackWriter.nextStep(facts));
    }

    private Flux<AssistantStreamEvent> generate(
            Long simulationId,
            Conversation conversation,
            DebriefFacts facts,
            boolean authenticated,
            long startNanos,
            String guestId,
            String clientAddress,
            Long userId) {
        DebriefNextStep nextStep = fallbackWriter.nextStep(facts);
        String dataBlock = buildDataBlock(facts, nextStep);
        StringBuilder rawReply = new StringBuilder();
        ThinkBlockStreamFilter thinkFilter = new ThinkBlockStreamFilter();
        Flux<AssistantStreamEvent> body = debriefGateway.stream(
                        debriefPrompt, List.of(), dataBlock)
                .concatMap(part -> switch (part) {
                    case ChatStreamPart.Delta delta -> visibleDelta(delta.text(), rawReply, thinkFilter);
                    case ChatStreamPart.Completed completed -> onBlockingThread(() -> finish(
                            simulationId, conversation, facts, completed, rawReply, authenticated, startNanos,
                            guestId, clientAddress, userId, nextStep));
                })
                .onErrorResume(error -> onBlockingThread(
                        () -> fallbackEvent(conversation, facts, authenticated, startNanos, nextStep)))
                .doOnCancel(() -> recordUsage(conversation, AssistantUsageOutcome.DEBRIEF_CANCELLED,
                        null, 0, authenticated, startNanos));
        return Flux.concat(Mono.just(new AssistantStreamEvent.Start(conversation.id())), body);
    }

    private Flux<AssistantStreamEvent> visibleDelta(
            String text, StringBuilder rawReply, ThinkBlockStreamFilter thinkFilter) {
        rawReply.append(text);
        String visible = thinkFilter.accept(text);
        return visible.isEmpty() ? Flux.empty() : Flux.just(new AssistantStreamEvent.Delta(visible));
    }

    private AssistantStreamEvent finish(
            Long simulationId,
            Conversation conversation,
            DebriefFacts facts,
            ChatStreamPart.Completed completed,
            StringBuilder rawReply,
            boolean authenticated,
            long startNanos,
            String guestId,
            String clientAddress,
            Long userId,
            DebriefNextStep nextStep) {
        GuardedReply guarded = replyGuard.clean(rawReply.toString());
        if (guarded.status() != GuardStatus.PASSED || guarded.text().isEmpty()) {
            return fallbackEvent(conversation, facts, authenticated, startNanos, nextStep);
        }
        String content = guarded.text();
        storeDebrief(simulationId, content, completed.step());
        quotaService.recordDebrief(guestId, clientAddress, userId, simulationId);
        remember(conversation.id(), content);
        recordUsage(conversation, AssistantUsageOutcome.DEBRIEF_ANSWERED,
                completed.step(), completed.fallbackCount(), authenticated, startNanos);
        return new AssistantStreamEvent.Done(content, conversation.id(), null, nextStep);
    }

    private AssistantStreamEvent fallbackEvent(
            Conversation conversation, DebriefFacts facts, boolean authenticated, long startNanos,
            DebriefNextStep nextStep) {
        String text = fallbackWriter.write(facts);
        remember(conversation.id(), text);
        recordUsage(conversation, AssistantUsageOutcome.DEBRIEF_FALLBACK, null, 0, authenticated, startNanos);
        return new AssistantStreamEvent.Done(text, conversation.id(), null, nextStep);
    }

    private Flux<AssistantStreamEvent> onBlockingThread(Callable<AssistantStreamEvent> task) {
        return Mono.fromCallable(task).subscribeOn(Schedulers.boundedElastic()).flux();
    }

    private Flux<AssistantStreamEvent> replies(
            String conversationId, String text, String action, DebriefNextStep nextStep) {
        return Flux.just(
                new AssistantStreamEvent.Start(conversationId),
                new AssistantStreamEvent.Done(text, conversationId, action, nextStep));
    }

    private void remember(String conversationId, String text) {
        chatMemory.add(conversationId, List.of(
                new UserMessage(DEBRIEF_USER_MESSAGE),
                new AssistantMessage(text)));
    }

    private void recordUsage(
            Conversation conversation,
            AssistantUsageOutcome outcome,
            String step,
            int fallbackCount,
            boolean authenticated,
            long startNanos) {
        boolean newConversation = conversation.newConversation()
                && outcome != AssistantUsageOutcome.DEBRIEF_CANCELLED;
        usageRecorder.record(new AssistantUsageEntry(
                LocalDateTime.now(),
                newConversation,
                authenticated,
                outcome,
                step,
                fallbackCount,
                (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startNanos) / 1_000_000L),
                DEBRIEF_USER_MESSAGE.length()));
    }

    private void storeDebrief(Long simulationId, String content, String provider) {
        try {
            debriefRepository.save(new SimulationDebrief(simulationId, content, provider));
        } catch (RuntimeException exception) {
            log.warn("Enregistrement du débrief impossible ({})", exception.getClass().getSimpleName());
        }
    }

    private ProfileHistory buildProfileHistory(
            Long simulationId,
            Simulation simulation,
            SimulationResultDTO result,
            Optional<User> authenticatedUser) {
        if (authenticatedUser.isEmpty()) {
            return null;
        }
        User user = authenticatedUser.get();
        if (UserResolver.GUEST_USERNAME.equals(user.getUsername())) {
            return null;
        }
        Long profileId = result.profileId();
        if (profileId == null || simulation.getCompletedAt() == null) {
            return null;
        }
        long previousCount = simulationRepository.countPreviousCompletedSimulations(
                user.getUsername(), profileId, SimulationStatus.COMPLETED,
                simulationId, simulation.getCompletedAt());
        if (previousCount <= 0) {
            return null;
        }
        List<Simulation> previous = simulationRepository.findPreviousCompletedSimulations(
                user.getUsername(), profileId, SimulationStatus.COMPLETED,
                simulationId, simulation.getCompletedAt(), PageRequest.of(0, 1));
        if (previous.isEmpty() || previous.get(0).getId() == null) {
            return null;
        }
        Simulation last = previous.get(0);
        try {
            SimulationResultDTO lastResult = simulationService.getSimulationResult(last.getId(), null);
            return new ProfileHistory(
                    previousCount,
                    last.isPlacement() ? "test de niveau" : "simulation",
                    difficultyLabel(last.getDifficulty()),
                    resultPercent(lastResult.successPercentage()));
        } catch (ResourceNotFoundException exception) {
            log.warn("Simulation précédente inaccessible pour l'historique du débrief ({})", last.getId());
            return null;
        }
    }

    private Comparison buildComparison(
            Long simulationId,
            Simulation simulation,
            SimulationResultDTO result,
            Optional<User> authenticatedUser) {
        if (authenticatedUser.isEmpty()) {
            return null;
        }
        User user = authenticatedUser.get();
        if (UserResolver.GUEST_USERNAME.equals(user.getUsername())) {
            return null;
        }
        Long profileId = result.profileId();
        if (profileId == null || result.difficulty() == null || simulation.getCompletedAt() == null) {
            return null;
        }
        List<Simulation> previous = simulationRepository.findPreviousCompletedSimulation(
                user.getUsername(),
                profileId,
                result.difficulty(),
                simulation.isPlacement(),
                SimulationStatus.COMPLETED,
                simulationId,
                simulation.getCompletedAt(),
                PageRequest.of(0, 1));
        if (previous.isEmpty() || previous.get(0).getId() == null) {
            return null;
        }
        Long previousId = previous.get(0).getId();
        SimulationResultDTO previousResult;
        try {
            previousResult = simulationService.getSimulationResult(previousId, null);
        } catch (ResourceNotFoundException exception) {
            log.warn("Simulation précédente inaccessible pour le débrief ({})", previousId);
            return null;
        }
        return compare(previousResult, result);
    }

    private Comparison compare(SimulationResultDTO previousResult, SimulationResultDTO currentResult) {
        int previousScore = resultPercent(previousResult.successPercentage());
        Map<String, CompetencyResult> previousByName = new LinkedHashMap<>();
        for (CompetencyResult competency : primaryCompetencies(previousResult)) {
            if (competency.name() != null) {
                previousByName.putIfAbsent(competency.name(), competency);
            }
        }
        List<CompetencyComparison> comparisons = new ArrayList<>();
        for (CompetencyResult current : primaryCompetencies(currentResult)) {
            CompetencyResult before = current.name() == null ? null : previousByName.get(current.name());
            if (before == null) {
                continue;
            }
            comparisons.add(new CompetencyComparison(
                    current.name(),
                    valueOrZero(before.correct()),
                    valueOrZero(before.total()),
                    valueOrZero(current.correct()),
                    valueOrZero(current.total())));
        }
        return new Comparison(previousScore, comparisons);
    }

    private List<CompetencyResult> primaryCompetencies(SimulationResultDTO result) {
        List<CompetencyResult> categories = safe(result.categoryResults());
        return categories.isEmpty() ? safe(result.skillResults()) : categories;
    }

    private int resultPercent(Double percentage) {
        return percentage == null ? 0 : (int) Math.round(percentage);
    }

    private int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private String profileName(SimulationResultDTO result) {
        Long profileId = result.profileId();
        if (profileId == null) {
            return UNKNOWN_PROFILE;
        }
        return profileRepository.findById(profileId)
                .map(Profile::getName)
                .filter(name -> !name.isBlank())
                .orElse(UNKNOWN_PROFILE);
    }

    private DebriefFacts buildFacts(
            SimulationResultDTO result,
            Simulation simulation,
            Long simulationId,
            String profileName,
            boolean placement,
            PlacementLevel estimatedLevel,
            DifficultyLevel nextPlacementLevel,
            Comparison comparison,
            ProfileHistory profileHistory) {
        List<QuestionSummaryDTO> questions = result.questions() == null ? List.of() : result.questions();
        int answered = countStatus(questions, QuestionStatus.ANSWERED);
        int timedOut = countStatus(questions, QuestionStatus.TIMED_OUT);
        int unanswered = countStatus(questions, QuestionStatus.UNANSWERED);
        int total = result.totalQuestions() != null ? result.totalQuestions() : questions.size();
        int correct = result.correctAnswersCount() != null ? result.correctAnswersCount() : 0;
        int scorePercent = result.successPercentage() == null
                ? 0
                : (int) Math.round(result.successPercentage());
        long totalSeconds = result.totalTimeSpentSeconds() == null ? 0 : result.totalTimeSpentSeconds();
        long averageSeconds = total == 0 ? 0 : Math.round((double) totalSeconds / total);
        Long simulationProfileId = simulation.getProfile() == null
                ? null
                : simulation.getProfile().getId();
        ChallengeType simulationMode = simulation.getMode() != null
                ? simulation.getMode()
                : result.mode();
        DifficultyLevel simulationDifficulty = simulation.getDifficulty() != null
                ? simulation.getDifficulty()
                : result.difficulty();
        List<Long> excludeChallengeIds = questions.stream()
                .map(QuestionSummaryDTO::challengeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return new DebriefFacts(
                profileName,
                difficultyLabel(result.difficulty()),
                modeLabel(result.mode()),
                placement,
                estimatedLevel == null ? null : estimatedLevel.label(),
                nextPlacementLevel == null ? null : difficultyLabel(nextPlacementLevel),
                scorePercent,
                correct,
                answered,
                total,
                timedOut,
                unanswered,
                averageSeconds,
                safe(result.categoryResults()),
                safe(result.skillResults()),
                safe(result.weakCategoryResults()),
                safe(result.weakSkillResults()),
                comparison,
                difficultyBreakdown(questions),
                profileHistory,
                debriefSignals.analyze(questions, estimatedTimes(questions), placement),
                simulationProfileId,
                simulationMode,
                simulationDifficulty,
                excludeChallengeIds,
                simulationId);
    }

    private Map<Long, Integer> estimatedTimes(List<QuestionSummaryDTO> questions) {
        List<Long> ids = questions.stream()
                .map(QuestionSummaryDTO::challengeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> times = new HashMap<>();
        for (Challenge challenge : challengeRepository.findAllById(ids)) {
            if (challenge.getId() != null && challenge.getEstimatedTimeSeconds() != null) {
                times.put(challenge.getId(), challenge.getEstimatedTimeSeconds());
            }
        }
        return times;
    }

    private List<DifficultyBreakdown> difficultyBreakdown(List<QuestionSummaryDTO> questions) {
        Map<DifficultyLevel, int[]> counts = new EnumMap<>(DifficultyLevel.class);
        for (QuestionSummaryDTO question : questions) {
            DifficultyLevel difficulty = question.difficulty();
            if (difficulty == null) {
                continue;
            }
            int[] count = counts.computeIfAbsent(difficulty, key -> new int[2]);
            count[1]++;
            if (Boolean.TRUE.equals(question.isCorrect())) {
                count[0]++;
            }
        }
        List<DifficultyBreakdown> breakdown = new ArrayList<>();
        for (Map.Entry<DifficultyLevel, int[]> entry : counts.entrySet()) {
            breakdown.add(new DifficultyBreakdown(
                    difficultyLabel(entry.getKey()), entry.getValue()[0], entry.getValue()[1]));
        }
        return breakdown;
    }

    private int countStatus(List<QuestionSummaryDTO> questions, QuestionStatus status) {
        return (int) questions.stream()
                .filter(question -> question.status() == status)
                .count();
    }

    private List<CompetencyResult> safe(List<CompetencyResult> results) {
        return results == null ? List.of() : results;
    }

    private String difficultyLabel(DifficultyLevel difficulty) {
        if (difficulty == null) {
            return "non précisé";
        }
        return switch (difficulty) {
            case JUNIOR -> "Junior";
            case INTERMEDIATE -> "Intermédiaire";
            case ADVANCED -> "Avancé";
        };
    }

    private String modeLabel(ChallengeType mode) {
        if (mode == null) {
            return "non précisé";
        }
        return switch (mode) {
            case SITUATIONAL_QCM -> "QCM";
            case PROBLEM_SOLVING -> "Résolution de problème";
            case CODE_REVIEW -> "Revue de code";
            case ARCHITECTURE -> "Architecture";
            case SEQUENTIAL_REASONING -> "Raisonnement séquentiel";
        };
    }

    private String buildDataBlock(DebriefFacts facts, DebriefNextStep nextStep) {
        HireVerdict hireVerdict = fallbackWriter.hireVerdict(facts);
        Tone tone = voiceSelector.toneFor(hireVerdict);
        Long previousCount = facts.profileHistory() == null ? null : facts.profileHistory().previousCount();
        Voice voice = voiceSelector.select(facts.simulationId(), previousCount);
        String opening = debriefOpenings.opening(voice, tone, facts.simulationId());
        StringBuilder block = new StringBuilder();
        block.append("Profil : ").append(facts.profileName()).append('\n');
        block.append("Mode : ").append(facts.mode()).append('\n');
        block.append("Difficulté : ").append(facts.difficulty()).append('\n');
        block.append("Test de niveau : ").append(facts.placement() ? "oui" : "non").append('\n');
        block.append("Niveau estimé : ")
                .append(facts.estimatedLevel() == null ? "non précisé" : facts.estimatedLevel()).append('\n');
        block.append("Niveau suivant proposé : ")
                .append(facts.nextPlacementLevel() == null ? NONE : facts.nextPlacementLevel()).append('\n');
        block.append("Prochaine étape proposée : ")
                .append(nextStep == null ? NONE : nextStep.label()).append('\n');
        block.append("Score : ").append(facts.scorePercent()).append(" %\n");
        block.append("Verdict sur le niveau : ").append(hireVerdict.label()).append('\n');
        block.append("Ton imposé : ").append(tone.label()).append(" : ")
                .append(tone.instruction()).append('\n');
        block.append("Voix : ").append(voice.label()).append(" — ")
                .append(voice.description()).append('\n');
        block.append("Phrase d'ouverture suggérée : ").append(opening).append('\n');
        block.append("Par difficulté des questions : ")
                .append(formatDifficultyBreakdown(facts.difficultyBreakdown())).append('\n');
        if (facts.comparison() == null) {
            block.append("Simulation précédente : aucune\n");
        } else {
            block.append("Simulation précédente - score : ")
                    .append(facts.comparison().previousScorePercent()).append(" %\n");
            block.append("Simulation précédente - compétences : ")
                    .append(formatComparison(facts.comparison().competencies())).append('\n');
        }
        if (facts.profileHistory() != null) {
            block.append(formatProfileHistory(facts.profileHistory())).append('\n');
        }
        block.append("Bonnes réponses / répondues / total : ")
                .append(facts.correctAnswers()).append(" / ")
                .append(facts.answeredQuestions()).append(" / ")
                .append(facts.totalQuestions()).append('\n');
        block.append("Hors temps : ").append(facts.timedOutQuestions()).append('\n');
        block.append("Sans réponse : ").append(facts.unansweredQuestions()).append('\n');
        block.append("Temps moyen par question : ")
                .append(facts.averageSecondsPerQuestion()).append(" s\n");
        appendObservations(block, facts.observations());
        block.append("Catégories : ").append(formatCompetencies(facts.categories())).append('\n');
        block.append("Compétences : ").append(formatCompetencies(facts.skills())).append('\n');
        block.append("Catégories faibles : ").append(formatNames(facts.weakCategories())).append('\n');
        block.append("Compétences faibles : ").append(formatNames(facts.weakSkills()));
        return "<donnees>\n" + block + "\n</donnees>";
    }

    private void appendObservations(StringBuilder block, List<Observation> observations) {
        if (observations == null || observations.isEmpty()) {
            return;
        }
        block.append("Observations (de la plus marquante à la moins marquante) :\n");
        for (Observation observation : observations) {
            block.append("- ").append(observation.line()).append('\n');
        }
    }

    private String formatProfileHistory(ProfileHistory history) {
        String count = history.previousCount()
                + (history.previousCount() == 1 ? " simulation" : " simulations");
        return "Historique sur ce profil : " + count + " avant celle-ci ; la dernière : "
                + history.lastType() + ", " + history.lastDifficulty() + ", "
                + history.lastScorePercent() + " %";
    }

    private String formatCompetencies(List<CompetencyResult> results) {
        if (results.isEmpty()) {
            return NONE;
        }
        return results.stream()
                .map(result -> result.name() + " : " + result.correct() + "/" + result.total())
                .collect(Collectors.joining(SEPARATOR));
    }

    private String formatDifficultyBreakdown(List<DifficultyBreakdown> breakdown) {
        if (breakdown.isEmpty()) {
            return NONE;
        }
        return breakdown.stream()
                .map(item -> item.label() + " " + item.correct() + "/" + item.total())
                .collect(Collectors.joining(DIFFICULTY_SEPARATOR));
    }

    private String formatNames(List<CompetencyResult> results) {
        if (results.isEmpty()) {
            return NONE;
        }
        return results.stream()
                .map(CompetencyResult::name)
                .collect(Collectors.joining(SEPARATOR));
    }

    private String formatComparison(List<CompetencyComparison> comparisons) {
        if (comparisons.isEmpty()) {
            return NONE;
        }
        return comparisons.stream()
                .map(comparison -> comparison.name() + " : "
                        + comparison.beforeCorrect() + "/" + comparison.beforeTotal()
                        + " → "
                        + comparison.afterCorrect() + "/" + comparison.afterTotal())
                .collect(Collectors.joining(SEPARATOR));
    }

    private String loadPrompt(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de charger le prompt de débrief de l'assistant.", exception);
        }
    }
}
