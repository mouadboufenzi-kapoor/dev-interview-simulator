package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.dto.DebriefNextStep.NextSimulation;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.entity.UserLevel;
import com.interview.simulator.user.entity.UserLevelId;
import com.interview.simulator.user.repository.UserLevelRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
public class LaboboToolData {

    static final int MIN_CATEGORY_ANSWERS = 3;
    static final int WEAK_CATEGORY_LIMIT = 5;
    static final int CATALOGUE_CATEGORY_LIMIT = 12;
    static final String SUGGESTION_LABEL_PREFIX = "Lancer ";

    private final SimulationRepository simulationRepository;
    private final ChallengeRepository challengeRepository;
    private final ProfileRepository profileRepository;
    private final UserLevelRepository userLevelRepository;

    public LaboboToolData(
            SimulationRepository simulationRepository,
            ChallengeRepository challengeRepository,
            ProfileRepository profileRepository,
            UserLevelRepository userLevelRepository) {
        this.simulationRepository = simulationRepository;
        this.challengeRepository = challengeRepository;
        this.profileRepository = profileRepository;
        this.userLevelRepository = userLevelRepository;
    }

    @Transactional(readOnly = true)
    public String levels(Long userId) {
        List<Object[]> rows = simulationRepository.findUserProfileStats(userId);
        if (rows.isEmpty()) {
            return "Aucune simulation terminée pour l'instant.";
        }
        Map<Long, long[]> stats = new LinkedHashMap<>();
        for (Object[] row : rows) {
            stats.put(toLong(row[0]), new long[]{toLong(row[1]), toLong(row[2]), toLong(row[3])});
        }
        Map<Long, DifficultyLevel> stored = new HashMap<>();
        userLevelRepository.findAllById(stats.keySet().stream()
                        .map(profileId -> new UserLevelId(userId, profileId))
                        .toList())
                .forEach(entry -> storeLevel(stored, entry));
        List<String> lines = new ArrayList<>();
        profileRepository.findAllById(stats.keySet()).stream()
                .sorted(Comparator.comparingInt(Profile::getDisplayOrder))
                .forEach(profile -> {
                    long[] values = stats.get(profile.getId());
                    lines.add(profile.getCode() + " (" + profile.getName() + ") : niveau "
                            + label(stored.getOrDefault(profile.getId(), DifficultyLevel.JUNIOR))
                            + ", " + percent(values[1], values[0]) + " % de réussite sur "
                            + values[0] + " réponses, " + values[2] + " simulations.");
                });
        return String.join("\n", lines);
    }

    @Transactional(readOnly = true)
    public String weakCategories(Long userId) {
        List<Object[]> rows = simulationRepository.findUserCategoryStats(userId, MIN_CATEGORY_ANSWERS);
        if (rows.isEmpty()) {
            return "Pas encore assez de réponses pour repérer des points faibles (minimum "
                    + MIN_CATEGORY_ANSWERS + " réponses par catégorie).";
        }
        return rows.stream()
                .sorted(Comparator.comparingDouble(row -> ratio(toLong(row[3]), toLong(row[2]))))
                .limit(WEAK_CATEGORY_LIMIT)
                .map(row -> row[0] + " · " + row[1] + " : " + percent(toLong(row[3]), toLong(row[2]))
                        + " % de réussite sur " + toLong(row[2]) + " réponses.")
                .collect(Collectors.joining("\n"));
    }

    @Transactional(readOnly = true)
    public String catalogue(String profileCode) {
        if (profileCode == null || profileCode.isBlank()) {
            return profilesCatalogue();
        }
        Optional<Profile> profile = activeProfile(profileCode);
        if (profile.isEmpty()) {
            return "Profil inconnu. Profils disponibles : " + profileCodes() + ".";
        }
        Map<String, Map<DifficultyLevel, Long>> counts = new TreeMap<>();
        for (Object[] row : challengeRepository.countCatalogueByCategory(profile.get())) {
            counts.computeIfAbsent((String) row[0], key -> new EnumMap<>(DifficultyLevel.class))
                    .put((DifficultyLevel) row[1], toLong(row[2]));
        }
        if (counts.isEmpty()) {
            return "Aucune question disponible pour " + profile.get().getName() + ".";
        }
        return counts.entrySet().stream()
                .sorted(Comparator.comparingLong(
                        (Map.Entry<String, Map<DifficultyLevel, Long>> entry) -> -total(entry.getValue())))
                .limit(CATALOGUE_CATEGORY_LIMIT)
                .map(entry -> entry.getKey() + " : " + byLevel(entry.getValue()))
                .collect(Collectors.joining("\n", profile.get().getName() + " (questions par catégorie)\n", ""));
    }

    @Transactional(readOnly = true)
    public Optional<DebriefNextStep> suggestion(
            Long userId, String profileCode, String categoryName, String difficulty) {
        Optional<Profile> found = activeProfile(profileCode);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Profile profile = found.get();
        ChallengeType mode = simulationMode(profile);
        if (mode == null) {
            return Optional.empty();
        }
        Optional<Category> category = Optional.ofNullable(categoryName)
                .filter(name -> !name.isBlank())
                .flatMap(name -> profile.getCategories().stream()
                        .filter(candidate -> normalize(candidate.getName()).equals(normalize(name)))
                        .findFirst());
        if (categoryName != null && !categoryName.isBlank() && category.isEmpty()) {
            return Optional.empty();
        }
        DifficultyLevel level = parseLevel(difficulty).orElseGet(() -> storedLevel(userId, profile));
        Set<String> categories = category.map(value -> Set.of(value.getName()))
                .orElseGet(() -> profile.getCategories().stream()
                        .map(Category::getName)
                        .collect(Collectors.toSet()));
        if (categories.isEmpty()
                || challengeRepository.countForSuggestion(profile, mode, level, categories) == 0) {
            return Optional.empty();
        }
        String label = SUGGESTION_LABEL_PREFIX
                + category.map(Category::getName).orElse(profile.getName())
                + " en " + label(level);
        return Optional.of(new DebriefNextStep(DebriefNextStep.KIND_SUGGESTED, label,
                new NextSimulation(mode, level, profile.getId(),
                        category.map(value -> Set.of(value.getId())).orElse(Set.of()),
                        Set.of(), Set.of())));
    }

    static Optional<DifficultyLevel> parseLevel(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String normalized = normalize(value);
        if (normalized.startsWith("jun") || normalized.startsWith("deb")) {
            return Optional.of(DifficultyLevel.JUNIOR);
        }
        if (normalized.startsWith("int")) {
            return Optional.of(DifficultyLevel.INTERMEDIATE);
        }
        if (normalized.startsWith("adv") || normalized.startsWith("ava") || normalized.startsWith("sen")) {
            return Optional.of(DifficultyLevel.ADVANCED);
        }
        return Optional.empty();
    }

    static String label(DifficultyLevel level) {
        return switch (level) {
            case JUNIOR -> "Junior";
            case INTERMEDIATE -> "Intermédiaire";
            case ADVANCED -> "Avancé";
        };
    }

    private String profilesCatalogue() {
        Map<String, Map<DifficultyLevel, Long>> counts = new LinkedHashMap<>();
        for (Object[] row : challengeRepository.countAvailableChallengesByProfileAndDifficulty(
                ContentStatus.VALIDATED)) {
            counts.computeIfAbsent(row[1] + " (" + row[2] + ")", key -> new EnumMap<>(DifficultyLevel.class))
                    .merge((DifficultyLevel) row[3], toLong(row[4]), Long::sum);
        }
        if (counts.isEmpty()) {
            return "Aucune question disponible.";
        }
        return counts.entrySet().stream()
                .map(entry -> entry.getKey() + " : " + byLevel(entry.getValue()))
                .collect(Collectors.joining("\n"));
    }

    private Optional<Profile> activeProfile(String profileCode) {
        if (profileCode == null || profileCode.isBlank()) {
            return Optional.empty();
        }
        return profileRepository.findByCode(profileCode.trim().toUpperCase(Locale.ROOT))
                .filter(Profile::isActive);
    }

    private String profileCodes() {
        return profileRepository.findAll().stream()
                .filter(Profile::isActive)
                .sorted(Comparator.comparingInt(Profile::getDisplayOrder))
                .map(Profile::getCode)
                .collect(Collectors.joining(", "));
    }

    private DifficultyLevel storedLevel(Long userId, Profile profile) {
        if (userId == null) {
            return DifficultyLevel.JUNIOR;
        }
        return userLevelRepository.findById(new UserLevelId(userId, profile.getId()))
                .map(UserLevel::getLevel)
                .orElse(DifficultyLevel.JUNIOR);
    }

    private static ChallengeType simulationMode(Profile profile) {
        if (Profile.allowsType(profile, ChallengeType.SITUATIONAL_QCM)) {
            return ChallengeType.SITUATIONAL_QCM;
        }
        return profile.getAllowedTypes().stream()
                .filter(type -> type != ChallengeType.ARCHITECTURE)
                .sorted()
                .findFirst()
                .orElse(null);
    }

    private static void storeLevel(Map<Long, DifficultyLevel> stored, UserLevel entry) {
        if (entry.getLevel() != null) {
            stored.put(entry.getId().getProfileId(), entry.getLevel());
        }
    }

    private static String byLevel(Map<DifficultyLevel, Long> counts) {
        return counts.entrySet().stream()
                .map(entry -> label(entry.getKey()) + " " + entry.getValue())
                .collect(Collectors.joining(", "));
    }

    private static long total(Map<DifficultyLevel, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    private static long percent(long part, long whole) {
        return whole == 0 ? 0 : Math.round(part * 100.0 / whole);
    }

    private static double ratio(long part, long whole) {
        return whole == 0 ? 0 : (double) part / whole;
    }

    private static long toLong(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }
}
