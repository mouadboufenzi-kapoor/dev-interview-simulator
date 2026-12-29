package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.dto.DebriefNextStep;
import com.interview.simulator.assistant.dto.DebriefNextStep.NextSimulation;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeOption;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.simulation.entity.SimulationAnswer;
import com.interview.simulator.simulation.repository.SimulationAnswerRepository;
import com.interview.simulator.simulation.repository.SimulationRepository;
import com.interview.simulator.user.entity.UserLevel;
import com.interview.simulator.user.entity.UserLevelId;
import com.interview.simulator.user.repository.UserLevelRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.format.DateTimeFormatter;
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
    static final int DEFAULT_MISTAKES = 3;
    static final int MAX_MISTAKES = 5;
    static final int DEFAULT_HISTORY = 5;
    static final int MAX_HISTORY = 10;
    static final int DEFAULT_PLAN_DAYS = 5;
    static final int MAX_PLAN_DAYS = 14;
    static final int MIN_PLAN_QUESTIONS = 5;
    static final double STRONG_SUCCESS_RATE = 0.7;
    static final int QUESTION_LIMIT = 220;
    static final int EXPLANATION_LIMIT = 350;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private static final String PLACEMENT_LABEL = "Lancer le test de niveau";
    private static final Set<String> STOP_WORDS = Set.of("des", "les", "et", "pour", "avec");
    private static final Set<String> GENERIC_WORDS = Set.of("fondamentaux", "securite", "evaluation", "reponse",
            "mise", "gestion", "parties", "qualite", "distributed", "system", "budget", "deploiement", "pilotage",
            "detection", "agents", "deep", "machine", "infra", "prompt", "planification", "architecture");

    private final SimulationRepository simulationRepository;
    private final ChallengeRepository challengeRepository;
    private final ProfileRepository profileRepository;
    private final UserLevelRepository userLevelRepository;
    private final SimulationAnswerRepository answerRepository;

    public LaboboToolData(
            SimulationRepository simulationRepository,
            ChallengeRepository challengeRepository,
            ProfileRepository profileRepository,
            UserLevelRepository userLevelRepository,
            SimulationAnswerRepository answerRepository) {
        this.answerRepository = answerRepository;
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
        Optional<Category> category = category(profile, categoryName);
        if (categoryName != null && !categoryName.isBlank() && category.isEmpty()) {
            return Optional.empty();
        }
        DifficultyLevel level = levelFor(userId, profile, difficulty);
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

    public DebriefNextStep placement(Profile profile) {
        if (profile == null) {
            return new DebriefNextStep(DebriefNextStep.KIND_PLACEMENT, PLACEMENT_LABEL, null);
        }
        return new DebriefNextStep(DebriefNextStep.KIND_PLACEMENT, PLACEMENT_LABEL + " " + profile.getName(),
                new NextSimulation(null, null, profile.getId(), Set.of(), Set.of(), Set.of()));
    }

    @Transactional(readOnly = true)
    public Optional<DebriefNextStep> inferSuggestion(Long userId, String message, String reply) {
        if (reply == null) {
            return Optional.empty();
        }
        String spokenReply = normalize(reply);
        boolean simulation = spokenReply.contains("simulation");
        boolean placementTest = spokenReply.contains("test de niveau");
        if (!simulation && !placementTest) {
            return Optional.empty();
        }
        String text = " " + normalize((message == null ? "" : message) + " " + reply).replaceAll("[^a-z0-9]+", " ") + " ";
        List<Profile> profiles = profileRepository.findAll().stream()
                .filter(Profile::isActive)
                .sorted(Comparator.comparingInt(Profile::getDisplayOrder))
                .toList();
        List<Profile> mentioned = profiles.stream().filter(profile -> mentions(text, profileWords(profile))).toList();
        java.util.Set<Long> namedParents = mentioned.stream()
                .map(Profile::getParentProfileId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        List<Profile> named = mentioned.stream().filter(profile -> !namedParents.contains(profile.getId())).toList();
        Profile chosenProfile = null;
        Category chosenCategory = null;
        for (Profile profile : named.isEmpty() ? profiles : named) {
            for (Category candidate : profile.getCategories()) {
                if (mentions(text, categoryWords(candidate.getName()))
                        && (chosenCategory == null || candidate.getName().length() > chosenCategory.getName().length())) {
                    chosenProfile = profile;
                    chosenCategory = candidate;
                }
            }
        }
        if (placementTest && (chosenCategory == null || !simulation)) {
            return Optional.of(placement(named.size() == 1 ? named.get(0) : null));
        }
        if (chosenProfile == null) {
            if (named.size() != 1) {
                return Optional.empty();
            }
            chosenProfile = named.get(0);
        }
        return suggestion(userId, chosenProfile.getCode(),
                chosenCategory == null ? null : chosenCategory.getName(), mentionedLevel(text));
    }

    private static boolean mentions(String text, List<String> words) {
        return words.stream().anyMatch(word -> text.contains(" " + word + " "));
    }

    private static List<String> profileWords(Profile profile) {
        String code = profile.getCode();
        List<String> stackWords = STACK_WORDS.get(code);
        if (stackWords != null) {
            return stackWords;
        }
        List<String> words = new java.util.ArrayList<>(significantWords(profile.getName()));
        if ("CYBERSECURITY".equals(code)) {
            words.add("cyber");
        } else if ("AI_ENGINEER".equals(code)) {
            words.add("ia");
        } else if ("IT_PROJECT_MANAGER".equals(code)) {
            words.add("chef de projet");
        }
        return words;
    }

    private static final Map<String, List<String>> STACK_WORDS = Map.of(
            "DEVELOPER_PHP", List.of("php", "symfony", "laravel"),
            "DEVELOPER_DOTNET", List.of("dotnet", "net", "csharp", "asp"),
            "DEVELOPER_NODE", List.of("node", "nodejs", "typescript", "javascript", "nestjs"));

    private static List<String> categoryWords(String name) {
        String whole = normalize(name).replaceAll("[^a-z0-9]+", " ").strip();
        List<String> words = new java.util.ArrayList<>();
        words.add(whole);
        List<String> parts = significantWords(name);
        if (!parts.isEmpty() && !GENERIC_WORDS.contains(parts.get(0))) {
            words.add(parts.get(0));
        }
        return words;
    }

    private static List<String> significantWords(String name) {
        return java.util.Arrays.stream(normalize(name).split("[^a-z0-9]+"))
                .filter(word -> word.length() >= 3 && !STOP_WORDS.contains(word))
                .toList();
    }

    private static String mentionedLevel(String text) {
        if (text.contains(" junior ") || text.contains(" debutant ")) {
            return "Junior";
        }
        if (text.contains(" intermediaire ") || text.contains(" confirme ")) {
            return "Intermédiaire";
        }
        if (text.contains(" avance ") || text.contains(" senior ")) {
            return "Avancé";
        }
        return null;
    }

    public Optional<Category> category(Profile profile, String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return Optional.empty();
        }
        String wanted = normalize(categoryName);
        List<Category> categories = List.copyOf(profile.getCategories());
        return categories.stream()
                .filter(candidate -> normalize(candidate.getName()).equals(wanted))
                .findFirst()
                .or(() -> categories.stream()
                        .filter(candidate -> normalize(candidate.getName()).contains(wanted))
                        .findFirst());
    }

    public DifficultyLevel levelFor(Long userId, Profile profile, String difficulty) {
        return parseLevel(difficulty).orElseGet(() -> storedLevel(userId, profile));
    }

    @Transactional(readOnly = true)
    public String recentMistakes(Long userId, String topic, Integer count) {
        int limit = bounded(count, DEFAULT_MISTAKES, MAX_MISTAKES);
        String cleaned = topic == null ? "" : topic.replaceAll("[%_\\\\]", " ").strip();
        String pattern = cleaned.isEmpty() ? "%" : "%" + cleaned + "%";
        List<Long> ids = simulationRepository.findRecentWrongAnswerIds(userId, pattern, limit);
        if (ids.isEmpty()) {
            return cleaned.isEmpty()
                    ? "Aucune erreur récente à revoir."
                    : "Aucune erreur récente sur « " + cleaned + " ».";
        }
        Map<Long, SimulationAnswer> answers = answerRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(SimulationAnswer::getId, answer -> answer));
        List<String> blocks = new ArrayList<>();
        for (Long id : ids) {
            SimulationAnswer answer = answers.get(id);
            if (answer != null) {
                blocks.add(mistake(answer));
            }
        }
        return String.join("\n\n", blocks);
    }

    @Transactional(readOnly = true)
    public String history(Long userId, Integer count) {
        List<Object[]> rows = simulationRepository.findRecentCompletedSimulations(
                userId, bounded(count, DEFAULT_HISTORY, MAX_HISTORY));
        if (rows.isEmpty()) {
            return "Aucune simulation terminée pour l'instant.";
        }
        return rows.stream().map(row -> {
            String date = row[0] instanceof Timestamp timestamp
                    ? timestamp.toLocalDateTime().format(DAY)
                    : "date inconnue";
            boolean placement = Boolean.TRUE.equals(row[4]);
            String kind = placement ? "Test de niveau" : modeLabel((String) row[2]) + " "
                    + levelLabel((String) row[3]);
            long questions = toLong(row[5]);
            long correct = toLong(row[6]);
            return date + " · " + row[1] + " · " + kind + " · " + correct + "/" + questions
                    + " (" + percent(correct, questions) + " %)";
        }).collect(Collectors.joining("\n"));
    }

    @Transactional(readOnly = true)
    public PreparationPlan plan(Long userId, String profileCode, Integer days) {
        Optional<Profile> found = activeProfile(profileCode);
        if (found.isEmpty()) {
            return new PreparationPlan("Profil inconnu. Profils disponibles : " + profileCodes() + ".",
                    Optional.empty());
        }
        Profile profile = found.get();
        int total = bounded(days, DEFAULT_PLAN_DAYS, MAX_PLAN_DAYS);
        DifficultyLevel level = storedLevel(userId, profile);
        Map<String, Long> available = new LinkedHashMap<>();
        challengeRepository.countCatalogueByCategory(profile).stream()
                .filter(row -> row[1] == level && toLong(row[2]) >= MIN_PLAN_QUESTIONS)
                .sorted(Comparator.comparingLong(row -> -toLong(row[2])))
                .forEach(row -> available.put((String) row[0], toLong(row[2])));
        if (available.isEmpty()) {
            return new PreparationPlan("Pas assez de questions " + label(level) + " pour " + profile.getName()
                    + " pour construire un plan.", Optional.empty());
        }
        Map<String, long[]> results = new LinkedHashMap<>();
        for (Object[] row : simulationRepository.findUserCategoryStats(userId, MIN_CATEGORY_ANSWERS)) {
            if (profile.getCode().equals(row[0])) {
                results.put((String) row[1], new long[]{toLong(row[2]), toLong(row[3])});
            }
        }
        List<String> focus = new ArrayList<>();
        results.entrySet().stream()
                .filter(entry -> available.containsKey(entry.getKey()))
                .filter(entry -> ratio(entry.getValue()[1], entry.getValue()[0]) < STRONG_SUCCESS_RATE)
                .sorted(Comparator.comparingDouble(entry -> ratio(entry.getValue()[1], entry.getValue()[0])))
                .forEach(entry -> focus.add(entry.getKey()));
        available.keySet().stream().filter(name -> !results.containsKey(name)).forEach(focus::add);
        available.keySet().stream().filter(name -> !focus.contains(name)).forEach(focus::add);
        int studyDays = total == 1 ? 1 : total - 1;
        List<String> lines = new ArrayList<>();
        lines.add("Plan " + profile.getName() + " sur " + total + " jour" + (total > 1 ? "s" : "")
                + ", niveau " + label(level) + " :");
        for (int day = 0; day < studyDays; day++) {
            String name = focus.get(day % focus.size());
            long[] result = results.get(name);
            String status = result == null
                    ? "pas encore testé"
                    : percent(result[1], result[0]) + " % de réussite";
            lines.add("Jour " + (day + 1) + " : " + name + " (" + status + ", " + available.get(name)
                    + " questions)");
        }
        if (total > 1) {
            lines.add("Jour " + total + " : simulation générale " + label(level) + " pour te mettre en conditions.");
        }
        Optional<DebriefNextStep> firstDay = suggestion(userId, profile.getCode(), focus.get(0), level.name());
        return new PreparationPlan(String.join("\n", lines), firstDay);
    }

    public record PreparationPlan(String text, Optional<DebriefNextStep> firstDay) {
    }

    static String shorten(String text, int limit) {
        String compact = text.strip().replaceAll("\\s+", " ");
        if (compact.length() <= limit) {
            return compact;
        }
        int cut = compact.lastIndexOf(' ', limit);
        return compact.substring(0, cut > 0 ? cut : limit) + "…";
    }

    private String mistake(SimulationAnswer answer) {
        Challenge challenge = answer.getSimulationChallenge().getChallenge();
        List<ChallengeOption> options = challenge.getOptions().stream()
                .sorted(Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .toList();
        String chosen = answer.getSelectedOptions().stream()
                .sorted(Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .map(option -> option.getContent().strip())
                .collect(Collectors.joining(" + "));
        String correct = options.stream()
                .filter(ChallengeOption::isCorrect)
                .map(option -> option.getContent().strip())
                .collect(Collectors.joining(" + "));
        String categories = challenge.getCategories().stream()
                .map(Category::getName)
                .sorted()
                .collect(Collectors.joining(", "));
        StringBuilder text = new StringBuilder("Question : ").append(challenge.getTitle());
        if (!categories.isEmpty()) {
            text.append(" (").append(categories).append(")");
        }
        text.append("\nÉnoncé : ").append(shorten(challenge.getQuestion(), QUESTION_LIMIT))
                .append("\nSa réponse : ").append(chosen.isEmpty() ? "aucune (temps écoulé)" : chosen)
                .append("\nBonne réponse : ").append(correct);
        if (challenge.getExplanation() != null && !challenge.getExplanation().isBlank()) {
            text.append("\nExplication : ").append(shorten(challenge.getExplanation(), EXPLANATION_LIMIT));
        }
        return text.toString();
    }

    private static String modeLabel(String mode) {
        if (mode == null) {
            return "Simulation";
        }
        return switch (mode) {
            case "SITUATIONAL_QCM" -> "QCM";
            case "PROBLEM_SOLVING" -> "Résolution de problèmes";
            case "CODE_REVIEW" -> "Revue de code";
            case "ARCHITECTURE" -> "Architecture";
            case "SEQUENTIAL_REASONING" -> "Raisonnement séquentiel";
            default -> "Simulation";
        };
    }

    private static String levelLabel(String level) {
        if (level == null) {
            return "";
        }
        try {
            return label(DifficultyLevel.valueOf(level));
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }

    private static int bounded(Integer value, int defaultValue, int max) {
        if (value == null || value < 1) {
            return defaultValue;
        }
        return Math.min(value, max);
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

    public Optional<Profile> activeProfile(String profileCode) {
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
