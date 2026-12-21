package com.interview.simulator.user.service;

import com.interview.simulator.auth.service.AuthService;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.profile.service.ProfileService;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.dto.ProfileLevelResponse;
import com.interview.simulator.user.dto.UserLevelResponse;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserLevel;
import com.interview.simulator.user.entity.UserLevelId;
import com.interview.simulator.user.repository.UserLevelRepository;
import com.interview.simulator.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Niveau d'utilisateur stocké : il monte quand assez de questions d'un niveau,
 * réparties sur plusieurs thèmes, sont réussies, et ne baisse jamais.
 */
@Service
public class UserLevelService {

    private static final Logger LOGGER = LoggerFactory.getLogger(UserLevelService.class);

    /** Règle de montée de niveau, regroupée ici volontairement. */
    record LevelRule(int windowSize, int requiredSuccessRate, int requiredCategoryCount) {
    }

    static final LevelRule JUNIOR_RULE = new LevelRule(30, 70, 3);
    static final LevelRule SENIOR_TRACK_RULE = new LevelRule(60, 75, 4);

    private static final List<DifficultyLevel> LEVEL_ORDER =
            List.of(DifficultyLevel.JUNIOR, DifficultyLevel.INTERMEDIATE, DifficultyLevel.ADVANCED);

    private final SimulationRepository simulationRepository;
    private final UserRepository userRepository;
    private final UserLevelRepository userLevelRepository;
    private final ProfileRepository profileRepository;
    private final ProfileService profileService;
    private final UserResolver userResolver;

    public UserLevelService(SimulationRepository simulationRepository,
                            UserRepository userRepository,
                            UserLevelRepository userLevelRepository,
                            ProfileRepository profileRepository,
                            ProfileService profileService,
                            UserResolver userResolver) {
        this.simulationRepository = simulationRepository;
        this.userRepository = userRepository;
        this.userLevelRepository = userLevelRepository;
        this.profileRepository = profileRepository;
        this.profileService = profileService;
        this.userResolver = userResolver;
    }

    /** Avancement vers le niveau suivant (null si le niveau le plus haut est atteint). */
    public record LevelProgress(
            DifficultyLevel currentLevel,
            DifficultyLevel nextLevel,
            int answeredCount,
            int successRatePercent,
            int categoryCount,
            int simulationCount
    ) {
    }

    /** Réponses récentes d'un niveau et nombre de thèmes distincts qu'elles couvrent. */
    record LevelWindow(List<Boolean> answers, int categoryCount) {
        static final LevelWindow EMPTY = new LevelWindow(List.of(), 0);
    }

    /**
     * Avancement vers le niveau suivant, mesuré sur les questions du niveau
     * actuel : ce sont elles qui font monter de niveau.
     */
    public LevelProgress describeProgress(User user, Profile profile) {
        DifficultyLevel currentLevel = storedLevel(user, profile);
        DifficultyLevel nextLevel = nextLevelOf(currentLevel);
        LevelWindow window = nextLevel == null ? LevelWindow.EMPTY : loadWindow(user, profile, currentLevel);
        int simulationCount = nextLevel == null ? 0 : simulationRepository.countRecentAnswerSimulations(
                user.getId(), currentLevel.name(), ruleFor(currentLevel).windowSize(), profile.getId());
        return new LevelProgress(currentLevel, nextLevel, window.answers().size(),
                successRate(window.answers()), window.categoryCount(), simulationCount);
    }

    /** État de progression de l'utilisateur connecté (endpoint /api/user/level). */
    @Transactional(readOnly = true)
    public UserLevelResponse getCurrentProgress(Long profileId) {
        User user = userResolver.currentAuthenticatedOrNull()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Authentification requise pour consulter ton niveau."));
        LevelProgress progress = describeProgress(
                user, profileService.resolveDashboardProfile(profileId, user));
        LevelRule rule = ruleFor(progress.currentLevel());
        return new UserLevelResponse(
                progress.currentLevel().name(),
                progress.nextLevel() != null ? progress.nextLevel().name() : null,
                progress.answeredCount(),
                rule.windowSize(),
                progress.successRatePercent(),
                rule.requiredSuccessRate(),
                progress.categoryCount(),
                rule.requiredCategoryCount(),
                progress.simulationCount());
    }

    @Transactional(readOnly = true)
    public List<ProfileLevelResponse> getProfileLevels() {
        User user = userResolver.currentAuthenticatedOrNull()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Authentification requise pour consulter tes profils."));
        Profile activeProfile = profileService.resolveDashboardProfile(null, user);
        Set<Long> profileIds = new LinkedHashSet<>(
                simulationRepository.findDistinctProfileIdsByUserId(user.getId()));
        profileIds.add(activeProfile.getId());
        Map<Long, DifficultyLevel> levels = new HashMap<>();
        userLevelRepository.findAllById(profileIds.stream()
                        .map(profileId -> new UserLevelId(user.getId(), profileId))
                        .toList())
                .forEach(entry -> {
                    if (entry.getLevel() != null) {
                        levels.put(entry.getId().getProfileId(), entry.getLevel());
                    }
                });
        return profileRepository.findAllById(profileIds).stream()
                .sorted(Comparator.comparingInt(Profile::getDisplayOrder)
                        .thenComparing(Profile::getName))
                .map(profile -> new ProfileLevelResponse(
                        profile.getId(),
                        profile.getCode(),
                        profile.getName(),
                        levels.getOrDefault(profile.getId(), DifficultyLevel.JUNIOR).name()))
                .toList();
    }

    /**
     * Met à jour le niveau stocké uniquement s'il monte. « Au mieux » : toute
     * erreur est journalisée et n'interrompt jamais l'appelant.
     */
    public void updateStoredLevel(User user, Profile profile) {
        if (user == null || user.getId() == null || profile == null || profile.getId() == null) {
            return;
        }
        try {
            Map<DifficultyLevel, LevelWindow> windows = new EnumMap<>(DifficultyLevel.class);
            for (DifficultyLevel level : LEVEL_ORDER) {
                windows.put(level, loadWindow(user, profile, level));
            }
            DifficultyLevel currentLevel = storedLevel(user, profile);
            DifficultyLevel target = highestOf(currentLevel, levelFromWindows(windows));
            if (!target.equals(currentLevel)) {
                userLevelRepository.save(new UserLevel(
                        new UserLevelId(user.getId(), profile.getId()), target));
            }
            if (AuthService.DEFAULT_PROFILE_CODE.equals(profile.getCode())) {
                DifficultyLevel legacyLevel = user.getLevel() == null
                        ? DifficultyLevel.JUNIOR
                        : user.getLevel();
                DifficultyLevel updatedLegacyLevel = highestOf(legacyLevel, target);
                if (!updatedLegacyLevel.equals(user.getLevel())) {
                    user.setLevel(updatedLegacyLevel);
                    userRepository.save(user);
                }
            }
        } catch (RuntimeException exception) {
            LOGGER.warn("Mise à jour du niveau impossible pour l'utilisateur {}.", user.getId(), exception);
        }
    }

    /** Junior se valide vite ; Intermédiaire et Avancé, qui mènent à Senior, sont plus exigeants. */
    static LevelRule ruleFor(DifficultyLevel level) {
        return level == DifficultyLevel.JUNIOR ? JUNIOR_RULE : SENIOR_TRACK_RULE;
    }

    /** Un niveau est validé avec une fenêtre pleine, le taux de réussite et le nombre de thèmes requis. */
    static boolean isLevelValidated(LevelWindow window, LevelRule rule) {
        if (window == null || window.answers().size() < rule.windowSize()
                || window.categoryCount() < rule.requiredCategoryCount()) {
            return false;
        }
        long correct = window.answers().stream().filter(Boolean.TRUE::equals).count();
        return correct * 100 >= (long) rule.requiredSuccessRate() * window.answers().size();
    }

    /**
     * Niveau atteint à partir des fenêtres de réponses : le suivant du plus haut
     * niveau validé, plafonné au dernier niveau ; JUNIOR si aucun n'est validé.
     * Un niveau supérieur validé rend les niveaux inférieurs validés.
     */
    static DifficultyLevel levelFromWindows(Map<DifficultyLevel, LevelWindow> windows) {
        int highestValidated = -1;
        for (int index = 0; index < LEVEL_ORDER.size(); index++) {
            DifficultyLevel level = LEVEL_ORDER.get(index);
            if (isLevelValidated(windows.get(level), ruleFor(level))) {
                highestValidated = index;
            }
        }
        if (highestValidated < 0) {
            return DifficultyLevel.JUNIOR;
        }
        return LEVEL_ORDER.get(Math.min(highestValidated + 1, LEVEL_ORDER.size() - 1));
    }

    /** Le niveau ne baisse jamais : on garde le plus haut des deux. */
    static DifficultyLevel highestOf(DifficultyLevel current, DifficultyLevel candidate) {
        return LEVEL_ORDER.indexOf(candidate) > LEVEL_ORDER.indexOf(current) ? candidate : current;
    }

    static DifficultyLevel nextLevelOf(DifficultyLevel level) {
        int index = LEVEL_ORDER.indexOf(level);
        return index < 0 || index + 1 >= LEVEL_ORDER.size() ? null : LEVEL_ORDER.get(index + 1);
    }

    private LevelWindow loadWindow(User user, Profile profile, DifficultyLevel level) {
        return new LevelWindow(
                simulationRepository.findRecentAnswerCorrectness(
                        user.getId(), level.name(), ruleFor(level).windowSize(), profile.getId()),
                simulationRepository.countRecentAnswerCategories(
                        user.getId(), level.name(), ruleFor(level).windowSize(), profile.getId()));
    }

    private DifficultyLevel storedLevel(User user, Profile profile) {
        return userLevelRepository.findById(new UserLevelId(user.getId(), profile.getId()))
                .map(UserLevel::getLevel)
                .filter(Objects::nonNull)
                .orElse(DifficultyLevel.JUNIOR);
    }

    private static int successRate(List<Boolean> recentAnswers) {
        if (recentAnswers.isEmpty()) {
            return 0;
        }
        long correct = recentAnswers.stream().filter(Boolean.TRUE::equals).count();
        return (int) Math.round(correct * 100.0 / recentAnswers.size());
    }
}
