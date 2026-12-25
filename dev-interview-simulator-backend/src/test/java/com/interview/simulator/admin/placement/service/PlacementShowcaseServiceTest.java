package com.interview.simulator.admin.placement.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interview.simulator.admin.challenge.validation.ChallengeLengthRules;
import com.interview.simulator.admin.placement.dto.ShowcaseApplyRequest;
import com.interview.simulator.admin.placement.dto.ShowcaseApplyResponse;
import com.interview.simulator.admin.placement.dto.ShowcaseCandidatesResponse;
import com.interview.simulator.admin.placement.dto.ShowcaseRestoreResponse;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeCondenseBackup;
import com.interview.simulator.challenge.entity.ChallengeOption;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.entity.SelectionType;
import com.interview.simulator.challenge.repository.ChallengeCondenseBackupRepository;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.challenge.service.ChallengeIdentityService;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlacementShowcaseServiceTest {

    private static final String ORIGINAL_CONTEXT = "Un service répond lentement depuis ce matin.";
    private static final String ORIGINAL_QUESTION = "Quelle action mène au diagnostic ?";
    private static final String ORIGINAL_EXPLANATION = "Vérifier d'abord la latence de la base cible.";
    private static final List<String> ORIGINAL_OPTIONS = List.of(
            "Lire les métriques de latence",
            "Redémarrer le serveur applicatif",
            "Changer la version du serveur",
            "Augmenter le nombre de connexions");
    private static final String SHORT_CONTEXT = "Le service est lent.";
    private static final String SHORT_QUESTION = "Que faire d'abord ?";
    private static final String SHORT_EXPLANATION = "Lire les métriques montre la base lente.";
    private static final List<String> SHORT_OPTIONS = List.of(
            "Lire les métriques de latence",
            "Redémarrer le serveur applicatif",
            "Changer la version du serveur",
            "Augmenter le nombre de connexions");

    @Mock private ProfileRepository profileRepository;
    @Mock private ProfilePlacementPositionRepository placementPositionRepository;
    @Mock private ChallengeRepository challengeRepository;
    @Mock private ChallengeCondenseBackupRepository backupRepository;
    private final ChallengeIdentityService identityService = new ChallengeIdentityService();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void candidatesReturnsOnlyThePlacementCellQuestionsWithLevelLimits() {
        Profile profile = profile(5L);
        when(profileRepository.findById(5L)).thenReturn(Optional.of(profile));
        when(placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(5L))
                .thenReturn(List.of(position(1, DifficultyLevel.JUNIOR, "Java")));
        Challenge first = challenge(7L);
        Challenge second = challenge(8L);
        when(challengeRepository.findShowcaseCandidates(
                profile, ChallengeType.SITUATIONAL_QCM, DifficultyLevel.JUNIOR, List.of("Java")))
                .thenReturn(List.of(first, second));

        ShowcaseCandidatesResponse response = service().candidates(5L, 1, 100);

        assertEquals(2, response.candidates().size());
        assertEquals(ChallengeLengthRules.limitsFor(DifficultyLevel.JUNIOR), response.limits());
        assertEquals(DifficultyLevel.JUNIOR, response.difficulty());
        assertEquals(ChallengeType.SITUATIONAL_QCM, response.challengeType());
        ShowcaseCandidatesResponse.Candidate candidate = response.candidates().stream()
                .filter(item -> item.id().equals(7L))
                .findFirst()
                .orElseThrow();
        assertEquals(ORIGINAL_CONTEXT, candidate.context());
        assertEquals(ORIGINAL_QUESTION, candidate.question());
        assertEquals(ORIGINAL_EXPLANATION, candidate.explanation());
        assertEquals(4, candidate.options().size());
        assertEquals(0, candidate.options().get(0).displayOrder());
        assertTrue(candidate.options().get(0).correct());
        assertFalse(candidate.options().get(1).correct());
    }

    @Test
    void applyIgnoresOptionsCountAndDisplayOrderMismatches() {
        Challenge challenge = challenge(7L);
        when(challengeRepository.findById(7L)).thenReturn(Optional.of(challenge));

        ShowcaseApplyResponse tooMany = service().apply(request(item(7L, SHORT_CONTEXT, SHORT_QUESTION,
                SHORT_EXPLANATION, List.of(option(0, SHORT_OPTIONS.get(0)), option(1, SHORT_OPTIONS.get(1)),
                        option(2, SHORT_OPTIONS.get(2)), option(3, SHORT_OPTIONS.get(3)),
                        option(4, "Option en trop")))));
        ShowcaseApplyResponse tooFew = service().apply(request(item(7L, SHORT_CONTEXT, SHORT_QUESTION,
                SHORT_EXPLANATION, List.of(option(0, SHORT_OPTIONS.get(0)), option(1, SHORT_OPTIONS.get(1)),
                        option(2, SHORT_OPTIONS.get(2))))));
        ShowcaseApplyResponse wrongOrder = service().apply(request(item(7L, SHORT_CONTEXT, SHORT_QUESTION,
                SHORT_EXPLANATION, List.of(option(0, SHORT_OPTIONS.get(0)), option(1, SHORT_OPTIONS.get(1)),
                        option(2, SHORT_OPTIONS.get(2)), option(4, SHORT_OPTIONS.get(3))))));

        assertEquals(0, tooMany.applied());
        assertEquals("options différentes de l'original", tooMany.skipped().get(0).reason());
        assertEquals("options différentes de l'original", tooFew.skipped().get(0).reason());
        assertEquals("options différentes de l'original", wrongOrder.skipped().get(0).reason());
        verify(challengeRepository, never()).save(any(Challenge.class));
        verify(backupRepository, never()).save(any(ChallengeCondenseBackup.class));
    }

    @Test
    void applyIgnoresEmptyFields() {
        Challenge challenge = challenge(7L);
        when(challengeRepository.findById(7L)).thenReturn(Optional.of(challenge));

        ShowcaseApplyResponse response = service().apply(request(item(7L, SHORT_CONTEXT, "   ",
                SHORT_EXPLANATION, shortOptions())));

        assertEquals(0, response.applied());
        assertEquals("champ vide", response.skipped().get(0).reason());
        verify(challengeRepository, never()).save(any(Challenge.class));
    }

    @Test
    void applyIgnoresALimitExceeded() {
        Challenge challenge = challenge(7L);
        when(challengeRepository.findById(7L)).thenReturn(Optional.of(challenge));

        ShowcaseApplyResponse response = service().apply(request(item(7L, SHORT_CONTEXT, SHORT_QUESTION,
                words(46), shortOptions())));

        assertEquals(0, response.applied());
        assertEquals("trop longue : explication 46/45 mots", response.skipped().get(0).reason());
        verify(challengeRepository, never()).save(any(Challenge.class));
    }

    @Test
    void applyIgnoresACorrectAnswerSpotByItsLength() {
        Challenge challenge = challenge(7L);
        when(challengeRepository.findById(7L)).thenReturn(Optional.of(challenge));
        List<ShowcaseApplyRequest.Option> options = List.of(
                option(0, words(10)),
                option(1, "alpha beta"),
                option(2, "alpha beta gamma"),
                option(3, "alpha beta gamma delta"));

        ShowcaseApplyResponse response = service().apply(request(item(7L, SHORT_CONTEXT, SHORT_QUESTION,
                SHORT_EXPLANATION, options)));

        assertEquals(0, response.applied());
        assertEquals("bonne réponse repérable à sa longueur", response.skipped().get(0).reason());
        verify(challengeRepository, never()).save(any(Challenge.class));
    }

    @Test
    void applySavesTheOriginalReplacesTheTextKeepsTheCorrectAnswerAndSetsShowcase() {
        Challenge challenge = challenge(7L);
        String originalHash = challenge.getContentHash();
        when(challengeRepository.findById(7L)).thenReturn(Optional.of(challenge));
        when(backupRepository.findByChallengeId(7L)).thenReturn(Optional.empty());

        ShowcaseApplyResponse response = service().apply(request(item(7L, SHORT_CONTEXT, SHORT_QUESTION,
                SHORT_EXPLANATION, shortOptions())));

        assertEquals(1, response.applied());
        assertTrue(response.skipped().isEmpty());
        ArgumentCaptor<ChallengeCondenseBackup> backupCaptor =
                ArgumentCaptor.forClass(ChallengeCondenseBackup.class);
        verify(backupRepository).save(backupCaptor.capture());
        ChallengeCondenseBackup backup = backupCaptor.getValue();
        assertEquals(7L, backup.getChallengeId());
        assertEquals(ORIGINAL_CONTEXT, backup.getContext());
        assertEquals(ORIGINAL_QUESTION, backup.getQuestion());
        assertEquals(ORIGINAL_EXPLANATION, backup.getExplanation());
        assertTrue(backup.getOptionsJson().contains("Lire les métriques de latence"));
        assertTrue(backup.getOptionsJson().contains("\"correct\":true"));
        assertEquals(SHORT_CONTEXT, challenge.getContext());
        assertEquals(SHORT_QUESTION, challenge.getQuestion());
        assertEquals(SHORT_EXPLANATION, challenge.getExplanation());
        assertEquals(SHORT_OPTIONS, challenge.getOptions().stream()
                .sorted(java.util.Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .map(ChallengeOption::getContent)
                .toList());
        assertTrue(optionWithOrder(challenge, 0).isCorrect());
        assertFalse(optionWithOrder(challenge, 1).isCorrect());
        assertFalse(optionWithOrder(challenge, 2).isCorrect());
        assertFalse(optionWithOrder(challenge, 3).isCorrect());
        assertTrue(challenge.isShowcase());
        assertEquals(ContentStatus.VALIDATED, challenge.getStatus());
        assertNotEquals(originalHash, challenge.getContentHash());
        assertEquals(identityService.contentHash(challenge), challenge.getContentHash());
        verify(challengeRepository).save(challenge);
    }

    @Test
    void secondApplyKeepsTheFirstBackup() {
        Challenge challenge = challenge(7L);
        when(challengeRepository.findById(7L)).thenReturn(Optional.of(challenge));
        when(backupRepository.findByChallengeId(7L))
                .thenReturn(Optional.empty(), Optional.of(new ChallengeCondenseBackup()));

        ShowcaseApplyResponse first = service().apply(request(item(7L, SHORT_CONTEXT, SHORT_QUESTION,
                SHORT_EXPLANATION, shortOptions())));
        ShowcaseApplyResponse second = service().apply(request(item(7L, "Service lent.",
                "Que vérifier ?", "Les métriques montrent la base lente.", shortOptions())));

        assertEquals(1, first.applied());
        assertEquals(1, second.applied());
        verify(backupRepository, times(1)).save(any(ChallengeCondenseBackup.class));
        assertEquals("Service lent.", challenge.getContext());
    }

    @Test
    void restorePutsBackTheOriginalTextAndUnsetsShowcase() {
        Challenge challenge = challenge(7L);
        String originalHash = challenge.getContentHash();
        challenge.setContext(SHORT_CONTEXT);
        challenge.setQuestion(SHORT_QUESTION);
        challenge.setExplanation(SHORT_EXPLANATION);
        challenge.getOptions().forEach(option -> option.setContent(SHORT_OPTIONS.get(option.getDisplayOrder())));
        challenge.setShowcase(true);
        challenge.setContentHash(identityService.contentHash(challenge));
        ChallengeCondenseBackup backup = new ChallengeCondenseBackup();
        backup.setChallengeId(7L);
        backup.setContext(ORIGINAL_CONTEXT);
        backup.setQuestion(ORIGINAL_QUESTION);
        backup.setExplanation(ORIGINAL_EXPLANATION);
        backup.setOptionsJson(backupOptionsJson());
        when(challengeRepository.findById(7L)).thenReturn(Optional.of(challenge));
        when(backupRepository.findByChallengeId(7L)).thenReturn(Optional.of(backup));

        ShowcaseRestoreResponse response = service().restore(7L);

        assertEquals(7L, response.challengeId());
        assertFalse(response.showcase());
        assertEquals(ORIGINAL_CONTEXT, challenge.getContext());
        assertEquals(ORIGINAL_QUESTION, challenge.getQuestion());
        assertEquals(ORIGINAL_EXPLANATION, challenge.getExplanation());
        assertEquals(ORIGINAL_OPTIONS, challenge.getOptions().stream()
                .sorted(java.util.Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .map(ChallengeOption::getContent)
                .toList());
        assertFalse(challenge.isShowcase());
        assertEquals(originalHash, challenge.getContentHash());
        assertEquals(identityService.contentHash(challenge), challenge.getContentHash());
        verify(challengeRepository).save(challenge);
    }

    @Test
    void applyRefusesMoreThanFortyItems() {
        List<ShowcaseApplyRequest.Item> items = java.util.stream.IntStream.range(0, 41)
                .mapToObj(index -> item((long) index, SHORT_CONTEXT, SHORT_QUESTION,
                        SHORT_EXPLANATION, shortOptions()))
                .toList();

        ApiException exception = assertThrows(ApiException.class,
                () -> service().apply(new ShowcaseApplyRequest(items)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    private PlacementShowcaseService service() {
        return new PlacementShowcaseService(profileRepository, placementPositionRepository,
                challengeRepository, backupRepository, identityService, objectMapper);
    }

    private Profile profile(Long id) {
        Profile profile = new Profile("TEST", "Test", null);
        ReflectionTestUtils.setField(profile, "id", id);
        return profile;
    }

    private ProfilePlacementPosition position(int displayOrder, DifficultyLevel difficulty, String categories) {
        return new ProfilePlacementPosition(
                new ProfilePlacementPositionId(5L, displayOrder),
                difficulty, ChallengeType.SITUATIONAL_QCM, categories);
    }

    private Challenge challenge(Long id) {
        Challenge challenge = new Challenge();
        ReflectionTestUtils.setField(challenge, "id", id);
        challenge.setType(ChallengeType.SITUATIONAL_QCM);
        challenge.setDifficulty(DifficultyLevel.JUNIOR);
        challenge.setSelectionType(SelectionType.SINGLE_CHOICE);
        challenge.setStatus(ContentStatus.VALIDATED);
        challenge.setActive(true);
        challenge.setContext(ORIGINAL_CONTEXT);
        challenge.setQuestion(ORIGINAL_QUESTION);
        challenge.setExplanation(ORIGINAL_EXPLANATION);
        for (int order = 0; order < ORIGINAL_OPTIONS.size(); order++) {
            ChallengeOption option = new ChallengeOption();
            option.setChallenge(challenge);
            option.setDisplayOrder(order);
            option.setContent(ORIGINAL_OPTIONS.get(order));
            option.setCorrect(order == 0);
            challenge.getOptions().add(option);
        }
        challenge.setContentHash(identityService.contentHash(challenge));
        return challenge;
    }

    private ChallengeOption optionWithOrder(Challenge challenge, int order) {
        return challenge.getOptions().stream()
                .filter(option -> option.getDisplayOrder() == order)
                .findFirst()
                .orElseThrow();
    }

    private ShowcaseApplyRequest request(ShowcaseApplyRequest.Item item) {
        return new ShowcaseApplyRequest(List.of(item));
    }

    private ShowcaseApplyRequest.Item item(
            Long challengeId,
            String context,
            String question,
            String explanation,
            List<ShowcaseApplyRequest.Option> options) {
        return new ShowcaseApplyRequest.Item(challengeId, context, question, explanation, options);
    }

    private ShowcaseApplyRequest.Option option(int displayOrder, String content) {
        return new ShowcaseApplyRequest.Option(displayOrder, content);
    }

    private List<ShowcaseApplyRequest.Option> shortOptions() {
        return List.of(
                option(0, SHORT_OPTIONS.get(0)),
                option(1, SHORT_OPTIONS.get(1)),
                option(2, SHORT_OPTIONS.get(2)),
                option(3, SHORT_OPTIONS.get(3)));
    }

    private String backupOptionsJson() {
        return "[{\"id\":null,\"content\":\"" + ORIGINAL_OPTIONS.get(0)
                + "\",\"correct\":true,\"displayOrder\":0},"
                + "{\"id\":null,\"content\":\"" + ORIGINAL_OPTIONS.get(1)
                + "\",\"correct\":false,\"displayOrder\":1},"
                + "{\"id\":null,\"content\":\"" + ORIGINAL_OPTIONS.get(2)
                + "\",\"correct\":false,\"displayOrder\":2},"
                + "{\"id\":null,\"content\":\"" + ORIGINAL_OPTIONS.get(3)
                + "\",\"correct\":false,\"displayOrder\":3}]";
    }

    private String words(int count) {
        return String.join(" ", java.util.Collections.nCopies(count, "mot"));
    }
}
