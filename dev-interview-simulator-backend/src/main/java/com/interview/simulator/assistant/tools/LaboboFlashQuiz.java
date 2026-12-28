package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.tools.FlashQuestionStore.Pending;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeOption;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service
public class LaboboFlashQuiz {

    static final int MIN_OPTIONS = 2;
    static final int MAX_OPTIONS = 6;
    static final int EXPLANATION_LIMIT = 450;
    static final String UNKNOWN_PROFILE = "Profil inconnu : utilise un code comme DEVELOPER ou DEVOPS_CLOUD.";
    static final String UNKNOWN_CATEGORY = "Catégorie inconnue pour ce profil. Vérifie avec catalogue.";
    static final String NO_QUESTION = "Aucune question flash disponible pour ces critères. Propose un autre "
            + "niveau ou une autre catégorie.";
    static final String NO_PENDING = "Aucune question flash en attente : propose d'en tirer une.";
    static final String WAIT_FOR_ANSWER = "La personne n'a pas encore répondu. Pose la question et attends "
            + "sa lettre avant de corriger.";
    static final String UNREADABLE_ANSWER = "Réponse illisible : demande à la personne une seule lettre "
            + "parmi les choix proposés.";

    static final String NEXT_QUESTION_HINT = "Tu en veux une autre ? Dis « encore », ou choisis un autre thème.";
    private static final Pattern LETTER_ANSWER = Pattern.compile(
            "^(?:(?:je\\s+(?:dis|choisis|prends|réponds|reponds)|ma\\s+réponse\\s+est|ma\\s+reponse\\s+est"
                    + "|réponse|reponse|la|le|c'est|c’est|plutôt|plutot|option)\\s+)*([a-f])\\s*[).!?]*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final ChallengeRepository challengeRepository;
    private final Consumer<List<Integer>> shuffler;
    private final LaboboToolData data;
    private final FlashQuestionStore store;

    @Autowired
    public LaboboFlashQuiz(ChallengeRepository challengeRepository, LaboboToolData data, FlashQuestionStore store) {
        this(challengeRepository, data, store, order -> Collections.shuffle(order));
    }

    LaboboFlashQuiz(ChallengeRepository challengeRepository, LaboboToolData data, FlashQuestionStore store,
            Consumer<List<Integer>> shuffler) {
        this.challengeRepository = challengeRepository;
        this.data = data;
        this.store = store;
        this.shuffler = shuffler;
    }

    @Transactional(readOnly = true)
    public String draw(LaboboToolSession session, String profileCode, String categoryName, String difficulty) {
        Optional<Profile> profile = data.activeProfile(profileCode);
        if (profile.isEmpty()) {
            return UNKNOWN_PROFILE;
        }
        Optional<Category> category = data.category(profile.get(), categoryName);
        if (categoryName != null && !categoryName.isBlank() && category.isEmpty()) {
            return UNKNOWN_CATEGORY;
        }
        DifficultyLevel level = data.levelFor(session.userId(), profile.get(), difficulty);
        Optional<Challenge> challenge = challengeRepository.findFlashCandidate(profile.get().getId(),
                        level.name(), category.map(Category::getId).orElse(0L))
                .stream()
                .findFirst()
                .flatMap(challengeRepository::findById);
        if (challenge.isEmpty()) {
            return NO_QUESTION;
        }
        List<Integer> order = new ArrayList<>();
        for (int index = 0; index < challenge.get().getOptions().size(); index++) {
            order.add(index);
        }
        shuffler.accept(order);
        List<ChallengeOption> options = orderedOptions(challenge.get(), order);
        if (options.size() < MIN_OPTIONS || options.size() > MAX_OPTIONS
                || options.stream().filter(ChallengeOption::isCorrect).count() != 1) {
            return NO_QUESTION;
        }
        store.put(session.conversationId(), challenge.get().getId(), session.id(), order);
        StringBuilder text = new StringBuilder("Question flash · ")
                .append(profile.get().getName()).append(" · ").append(LaboboToolData.label(level))
                .append(category.map(value -> " · " + value.getName()).orElse(""));
        if (challenge.get().getContext() != null && !challenge.get().getContext().isBlank()) {
            text.append("\nContexte : ").append(challenge.get().getContext().strip());
        }
        text.append("\nQuestion : ").append(challenge.get().getQuestion().strip());
        for (int index = 0; index < options.size(); index++) {
            text.append('\n').append(letter(index)).append(") ").append(options.get(index).getContent().strip());
        }
        text.append("\nConsigne : recopie le contexte, la question et les choix tels quels, chaque choix sur "
                + "sa ligne, puis demande sa lettre à la personne. Tu ne connais pas la bonne réponse : "
                + "ne la devine pas et ne donne aucun indice.");
        return text.toString();
    }

    @Transactional(readOnly = true)
    public String correct(LaboboToolSession session, String answer) {
        Optional<Pending> pending = store.find(session.conversationId());
        if (pending.isEmpty()) {
            return NO_PENDING;
        }
        if (pending.get().sessionId().equals(session.id())) {
            return WAIT_FOR_ANSWER;
        }
        Optional<Challenge> challenge = challengeRepository.findById(pending.get().challengeId());
        if (challenge.isEmpty()) {
            store.remove(session.conversationId());
            return NO_PENDING;
        }
        Optional<Evaluation> evaluation = evaluate(challenge.get(), index(answer), pending.get().order());
        if (evaluation.isEmpty()) {
            return UNREADABLE_ANSWER;
        }
        store.remove(session.conversationId());
        Evaluation result = evaluation.get();
        StringBuilder text = new StringBuilder();
        if (result.success()) {
            text.append("Résultat : bonne réponse, ").append(result.right()).append(".");
        } else {
            text.append("Résultat : raté. La personne a choisi ").append(result.chosen())
                    .append(" La bonne réponse était ").append(result.right());
        }
        result.explanation().ifPresent(explanation -> text.append("\nExplication officielle : ").append(explanation));
        text.append("\nConsigne : annonce ce résultat tel quel, commente en 2 ou 3 phrases avec tes mots, "
                + "puis propose une autre question flash.");
        return text.toString();
    }

    @Transactional(readOnly = true)
    public Optional<String> answerDirectly(String conversationId, String message) {
        if (message == null) {
            return Optional.empty();
        }
        Matcher matcher = LETTER_ANSWER.matcher(message.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        Optional<Pending> pending = store.find(conversationId);
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        Optional<Challenge> challenge = challengeRepository.findById(pending.get().challengeId());
        if (challenge.isEmpty()) {
            store.remove(conversationId);
            return Optional.empty();
        }
        Optional<Evaluation> evaluation = evaluate(challenge.get(), index(matcher.group(1)), pending.get().order());
        if (evaluation.isEmpty()) {
            return Optional.of("Cette lettre ne fait pas partie des choix : réponds avec l'une des lettres proposées.");
        }
        store.remove(conversationId);
        Evaluation result = evaluation.get();
        StringBuilder text = new StringBuilder(result.success()
                ? "✅ Bonne réponse : " + result.right()
                : "❌ Raté : tu as choisi " + result.chosen() + "\nLa bonne réponse était " + result.right());
        result.explanation().ifPresent(explanation -> text.append("\n\n").append(explanation));
        text.append("\n\n").append(NEXT_QUESTION_HINT);
        return Optional.of(text.toString());
    }

    private static Optional<Evaluation> evaluate(Challenge challenge, int chosen, List<Integer> order) {
        List<ChallengeOption> options = orderedOptions(challenge, order);
        if (chosen < 0 || chosen >= options.size()) {
            return Optional.empty();
        }
        int right = -1;
        for (int index = 0; index < options.size(); index++) {
            if (options.get(index).isCorrect()) {
                right = index;
            }
        }
        if (right < 0) {
            return Optional.empty();
        }
        String explanation = challenge.getExplanation();
        return Optional.of(new Evaluation(chosen == right,
                letter(chosen) + ") " + options.get(chosen).getContent().strip(),
                letter(right) + ") " + options.get(right).getContent().strip(),
                explanation == null || explanation.isBlank()
                        ? Optional.empty()
                        : Optional.of(LaboboToolData.shorten(explanation, EXPLANATION_LIMIT))));
    }

    private record Evaluation(boolean success, String chosen, String right, Optional<String> explanation) {
    }

    static int index(String answer) {
        if (answer == null) {
            return -1;
        }
        String cleaned = answer.strip().toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        if (cleaned.length() != 1) {
            return -1;
        }
        return cleaned.charAt(0) - 'A';
    }

    private static char letter(int index) {
        return (char) ('A' + index);
    }

    private static List<ChallengeOption> orderedOptions(Challenge challenge, List<Integer> order) {
        List<ChallengeOption> sorted = sortedOptions(challenge);
        if (order == null || order.size() != sorted.size()) {
            return sorted;
        }
        List<ChallengeOption> ordered = new ArrayList<>();
        for (Integer index : order) {
            ordered.add(sorted.get(index));
        }
        return ordered;
    }

    private static List<ChallengeOption> sortedOptions(Challenge challenge) {
        return challenge.getOptions().stream()
                .sorted(Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .collect(Collectors.toList());
    }
}
