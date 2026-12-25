package com.interview.simulator.admin.placement.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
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
import com.interview.simulator.challenge.repository.ChallengeCondenseBackupRepository;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.challenge.service.ChallengeIdentityService;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.exception.ResourceNotFoundException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class PlacementShowcaseService {

    private static final int MIN_COUNT = 1;
    private static final int MAX_COUNT = 100;
    private static final int MAX_APPLY_ITEMS = 40;
    private static final int MAX_CORRECT_OPTION_WORD_GAP = 6;
    private static final String CATEGORY_SEPARATOR = ",";
    private static final String REASON_QUESTION_NOT_FOUND = "question introuvable";
    private static final String REASON_NOT_VALIDATED = "question non validée";
    private static final String REASON_NOT_QCM = "type non QCM";
    private static final String REASON_EMPTY_FIELD = "champ vide";
    private static final String REASON_OPTIONS_MISMATCH = "options différentes de l'original";
    private static final String REASON_LENGTH_SPOT = "bonne réponse repérable à sa longueur";

    private final ProfileRepository profileRepository;
    private final ProfilePlacementPositionRepository placementPositionRepository;
    private final ChallengeRepository challengeRepository;
    private final ChallengeCondenseBackupRepository backupRepository;
    private final ChallengeIdentityService challengeIdentityService;
    private final ObjectMapper objectMapper;

    public PlacementShowcaseService(
            ProfileRepository profileRepository,
            ProfilePlacementPositionRepository placementPositionRepository,
            ChallengeRepository challengeRepository,
            ChallengeCondenseBackupRepository backupRepository,
            ChallengeIdentityService challengeIdentityService,
            ObjectMapper objectMapper) {
        this.profileRepository = profileRepository;
        this.placementPositionRepository = placementPositionRepository;
        this.challengeRepository = challengeRepository;
        this.backupRepository = backupRepository;
        this.challengeIdentityService = challengeIdentityService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public ShowcaseCandidatesResponse candidates(Long profileId, int displayOrder, int count) {
        if (count < MIN_COUNT || count > MAX_COUNT) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Le nombre de questions doit être compris entre " + MIN_COUNT + " et " + MAX_COUNT + ".");
        }
        Profile profile = findProfile(profileId);
        ProfilePlacementPosition position = findPosition(profileId, displayOrder);
        List<String> categories = splitCategories(position.getCategories());
        List<Challenge> found = categories.isEmpty()
                ? List.of()
                : new ArrayList<>(challengeRepository.findShowcaseCandidates(
                        profile, position.getChallengeType(), position.getDifficulty(), categories));
        Collections.shuffle(found);
        List<ShowcaseCandidatesResponse.Candidate> candidates = found.stream()
                .limit(count)
                .map(this::toCandidate)
                .toList();
        return new ShowcaseCandidatesResponse(
                profileId,
                displayOrder,
                position.getDifficulty(),
                position.getChallengeType(),
                ChallengeLengthRules.limitsFor(position.getDifficulty()),
                candidates);
    }

    @Transactional
    public ShowcaseApplyResponse apply(ShowcaseApplyRequest request) {
        List<ShowcaseApplyRequest.Item> items =
                request == null || request.items() == null ? List.of() : request.items();
        if (items.size() > MAX_APPLY_ITEMS) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    MAX_APPLY_ITEMS + " éléments maximum par requête.");
        }
        int applied = 0;
        List<ShowcaseApplyResponse.Skipped> skipped = new ArrayList<>();
        for (ShowcaseApplyRequest.Item item : items) {
            String reason = applyOne(item);
            if (reason == null) {
                applied++;
            } else {
                skipped.add(new ShowcaseApplyResponse.Skipped(
                        item == null ? null : item.challengeId(), reason));
            }
        }
        return new ShowcaseApplyResponse(applied, skipped);
    }

    @Transactional
    public ShowcaseRestoreResponse restore(Long challengeId) {
        Challenge challenge = challengeRepository.findById(challengeId)
                .orElseThrow(() -> new ResourceNotFoundException("Contenu introuvable."));
        ChallengeCondenseBackup backup = backupRepository.findByChallengeId(challengeId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Aucune sauvegarde trouvée pour cette question."));
        challenge.setContext(backup.getContext());
        challenge.setQuestion(backup.getQuestion());
        challenge.setExplanation(backup.getExplanation());
        Map<Integer, String> restoredContents = restoredOptionContents(backup);
        for (ChallengeOption option : challenge.getOptions()) {
            String content = restoredContents.get(option.getDisplayOrder());
            if (content != null) {
                option.setContent(content);
            }
        }
        challenge.setShowcase(false);
        challenge.setContentHash(challengeIdentityService.contentHash(challenge));
        challengeRepository.save(challenge);
        return new ShowcaseRestoreResponse(challengeId, false);
    }

    private String applyOne(ShowcaseApplyRequest.Item item) {
        if (item == null || item.challengeId() == null) {
            return REASON_QUESTION_NOT_FOUND;
        }
        Challenge challenge = challengeRepository.findById(item.challengeId()).orElse(null);
        if (challenge == null) {
            return REASON_QUESTION_NOT_FOUND;
        }
        if (challenge.getStatus() != ContentStatus.VALIDATED) {
            return REASON_NOT_VALIDATED;
        }
        if (challenge.getType() != ChallengeType.SITUATIONAL_QCM) {
            return REASON_NOT_QCM;
        }
        if (isEmpty(item.context()) || isEmpty(item.question()) || isEmpty(item.explanation())) {
            return REASON_EMPTY_FIELD;
        }
        List<ShowcaseApplyRequest.Option> requestedOptions =
                item.options() == null ? List.of() : item.options();
        if (requestedOptions.stream().anyMatch(option ->
                option == null || option.displayOrder() == null || isEmpty(option.content()))) {
            return REASON_EMPTY_FIELD;
        }
        Map<Integer, ChallengeOption> originalByOrder = optionsByOrder(challenge);
        Map<Integer, ShowcaseApplyRequest.Option> requestedByOrder = new HashMap<>();
        for (ShowcaseApplyRequest.Option option : requestedOptions) {
            if (requestedByOrder.put(option.displayOrder(), option) != null) {
                return REASON_OPTIONS_MISMATCH;
            }
        }
        if (originalByOrder.size() != requestedOptions.size()
                || !originalByOrder.keySet().equals(requestedByOrder.keySet())) {
            return REASON_OPTIONS_MISMATCH;
        }
        List<String> lengthProblems = ChallengeLengthRules.problems(
                challenge.getType(),
                challenge.getDifficulty(),
                item.context(),
                item.question(),
                item.explanation(),
                requestedOptions.stream()
                        .sorted(Comparator.comparingInt(ShowcaseApplyRequest.Option::displayOrder))
                        .map(ShowcaseApplyRequest.Option::content)
                        .toList());
        if (!lengthProblems.isEmpty()) {
            return String.join(" ; ", lengthProblems);
        }
        if (correctOptionIsSpotByLength(challenge, requestedByOrder)) {
            return REASON_LENGTH_SPOT;
        }
        saveOriginalBackup(challenge);
        challenge.setContext(item.context());
        challenge.setQuestion(item.question());
        challenge.setExplanation(item.explanation());
        for (Map.Entry<Integer, ChallengeOption> entry : originalByOrder.entrySet()) {
            entry.getValue().setContent(requestedByOrder.get(entry.getKey()).content());
        }
        challenge.setShowcase(true);
        challenge.setContentHash(challengeIdentityService.contentHash(challenge));
        challengeRepository.save(challenge);
        return null;
    }

    private boolean correctOptionIsSpotByLength(
            Challenge challenge, Map<Integer, ShowcaseApplyRequest.Option> requestedByOrder) {
        List<Integer> correctWords = new ArrayList<>();
        List<Integer> wrongWords = new ArrayList<>();
        for (ChallengeOption option : challenge.getOptions()) {
            ShowcaseApplyRequest.Option requested = requestedByOrder.get(option.getDisplayOrder());
            if (requested == null) {
                continue;
            }
            int words = ChallengeLengthRules.wordCount(requested.content());
            if (option.isCorrect()) {
                correctWords.add(words);
            } else {
                wrongWords.add(words);
            }
        }
        if (correctWords.isEmpty() || wrongWords.isEmpty()) {
            return false;
        }
        return Collections.max(correctWords) - Collections.min(wrongWords) > MAX_CORRECT_OPTION_WORD_GAP;
    }

    private void saveOriginalBackup(Challenge challenge) {
        if (backupRepository.findByChallengeId(challenge.getId()).isPresent()) {
            return;
        }
        ChallengeCondenseBackup backup = new ChallengeCondenseBackup();
        backup.setChallengeId(challenge.getId());
        backup.setContext(challenge.getContext());
        backup.setQuestion(challenge.getQuestion());
        backup.setExplanation(challenge.getExplanation());
        backup.setOptionsJson(serializeOptions(challenge));
        backupRepository.save(backup);
    }

    private String serializeOptions(Challenge challenge) {
        List<BackupOption> options = challenge.getOptions().stream()
                .sorted(Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .map(option -> new BackupOption(
                        option.getId(), option.getContent(), option.isCorrect(), option.getDisplayOrder()))
                .toList();
        try {
            return objectMapper.writeValueAsString(options);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sérialisation des options de sauvegarde impossible.", e);
        }
    }

    private Map<Integer, String> restoredOptionContents(ChallengeCondenseBackup backup) {
        try {
            List<BackupOption> options = objectMapper.readValue(
                    backup.getOptionsJson(), new TypeReference<List<BackupOption>>() {
                    });
            return options.stream().collect(Collectors.toMap(
                    BackupOption::displayOrder, BackupOption::content, (first, second) -> first));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sauvegarde des options illisible.", e);
        }
    }

    private Map<Integer, ChallengeOption> optionsByOrder(Challenge challenge) {
        Map<Integer, ChallengeOption> byOrder = new HashMap<>();
        for (ChallengeOption option : challenge.getOptions()) {
            byOrder.put(option.getDisplayOrder(), option);
        }
        return byOrder;
    }

    private ShowcaseCandidatesResponse.Candidate toCandidate(Challenge challenge) {
        List<ShowcaseCandidatesResponse.Option> options = challenge.getOptions().stream()
                .sorted(Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .map(option -> new ShowcaseCandidatesResponse.Option(
                        option.getDisplayOrder(), option.getContent(), option.isCorrect()))
                .toList();
        return new ShowcaseCandidatesResponse.Candidate(
                challenge.getId(),
                challenge.getDifficulty(),
                challenge.getContext(),
                challenge.getQuestion(),
                challenge.getExplanation(),
                options);
    }

    private Profile findProfile(Long profileId) {
        return profileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Profil introuvable."));
    }

    private ProfilePlacementPosition findPosition(Long profileId, int displayOrder) {
        return placementPositionRepository.findByIdProfileIdOrderByIdDisplayOrderAsc(profileId).stream()
                .filter(position -> position.getId().getDisplayOrder() == displayOrder)
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Position du mini-test introuvable."));
    }

    private List<String> splitCategories(String categories) {
        List<String> names = new ArrayList<>();
        if (categories == null) {
            return names;
        }
        for (String rawCategory : categories.split(CATEGORY_SEPARATOR, -1)) {
            String name = rawCategory.trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return names;
    }

    private boolean isEmpty(String value) {
        return value == null || value.isBlank();
    }

    record BackupOption(Long id, String content, boolean correct, int displayOrder) {
    }
}
