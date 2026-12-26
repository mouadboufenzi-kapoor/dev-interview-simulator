package com.interview.simulator.assistant.tools;

import com.interview.simulator.assistant.tools.FlashQuestionStore.Pending;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeOption;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.profile.entity.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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

    private final ChallengeRepository challengeRepository;
    private final LaboboToolData data;
    private final FlashQuestionStore store;

    public LaboboFlashQuiz(ChallengeRepository challengeRepository, LaboboToolData data, FlashQuestionStore store) {
        this.challengeRepository = challengeRepository;
        this.data = data;
        this.store = store;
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
        List<ChallengeOption> options = sortedOptions(challenge.get());
        if (options.size() < MIN_OPTIONS || options.size() > MAX_OPTIONS
                || options.stream().filter(ChallengeOption::isCorrect).count() != 1) {
            return NO_QUESTION;
        }
        store.put(session.conversationId(), challenge.get().getId(), session.id());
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
        List<ChallengeOption> options = sortedOptions(challenge.get());
        int chosen = index(answer);
        if (chosen < 0 || chosen >= options.size()) {
            return UNREADABLE_ANSWER;
        }
        store.remove(session.conversationId());
        int right = 0;
        for (int index = 0; index < options.size(); index++) {
            if (options.get(index).isCorrect()) {
                right = index;
            }
        }
        StringBuilder text = new StringBuilder();
        if (chosen == right) {
            text.append("Résultat : bonne réponse, ").append(letter(right)).append(").");
        } else {
            text.append("Résultat : raté. La personne a choisi ").append(letter(chosen)).append(") ")
                    .append(options.get(chosen).getContent().strip())
                    .append(" La bonne réponse était ").append(letter(right)).append(") ")
                    .append(options.get(right).getContent().strip());
        }
        String explanation = challenge.get().getExplanation();
        if (explanation != null && !explanation.isBlank()) {
            text.append("\nExplication officielle : ").append(LaboboToolData.shorten(explanation, EXPLANATION_LIMIT));
        }
        text.append("\nConsigne : commente en 2 ou 3 phrases avec tes mots, puis propose une autre question flash.");
        return text.toString();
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

    private static List<ChallengeOption> sortedOptions(Challenge challenge) {
        return challenge.getOptions().stream()
                .sorted(Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .collect(Collectors.toList());
    }
}
