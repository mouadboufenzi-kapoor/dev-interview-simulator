package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.DebriefSignals.Observation;
import com.interview.simulator.assistant.service.DebriefSignals.SignalType;
import com.interview.simulator.simulation.dto.SimulationResultDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
public class DebriefFallbackWriter {

    private static final String CONSOLIDATE_RECOMMENDATION =
            " Relance une simulation complète pour consolider tes acquis.";
    private static final String READY_RECOMMENDATION =
            " Enchaîne 2 ou 3 simulations pour confirmer que tu es prêt.";
    private static final int NOT_YET_MIN_SCORE = 50;
    private static final int HIRE_WITH_RESERVE_MIN_SCORE = 65;
    private static final int HIRE_MIN_SCORE = 80;
    private static final int PERFECT_SCORE = 100;
    private static final int EXPLANATION_MIN_SCORE = 50;
    private static final String JUNIOR_LEVEL = "Junior";
    private static final String BEGINNER_LEVEL = "Débutant";
    private static final String JUNIOR_INTERMEDIATE_LEVEL = "Junior – Intermédiaire";
    private static final String INTERMEDIATE_LEVEL = "Intermédiaire";
    private static final String SENIOR_LEVEL = "Senior";
    private static final String ADVANCED_CONFIRM_LEVEL = "Avancé à confirmer";
    private static final String ADVANCED_DIFFICULTY = "Avancé";
    private static final int UNKNOWN_LEVEL_RANK = -1;
    private static final int BEGINNER_RANK = 0;
    private static final int JUNIOR_RANK = 1;
    private static final int JUNIOR_INTERMEDIATE_RANK = 2;
    private static final int INTERMEDIATE_RANK = 3;
    private static final int SENIOR_RANK = 4;
    private static final int ADVANCED_CONFIRM_RANK = 5;
    private static final String HIRE_SENTENCE = "Si j'étais le recruteur en face, je te prendrais.";
    private static final String HIRE_WITH_RESERVE_SENTENCE =
            "Si j'étais le recruteur en face, je te prendrais, avec une réserve.";
    private static final String NOT_YET_SENTENCE =
            "Si j'étais le recruteur en face, je ne te prendrais pas encore.";
    private static final String NO_HIRE_SENTENCE =
            "Si j'étais le recruteur en face, je ne te prendrais pas.";

    private enum Verdict {
        FRAGILE,
        ENCOURAGING,
        SOLID,
        READY
    }

    public enum HireVerdict {
        HIRE("je le prendrais"),
        HIRE_WITH_RESERVE("je le prendrais, avec une réserve"),
        NOT_YET("je ne le prendrais pas encore"),
        NO_HIRE("je ne le prendrais pas");

        private final String label;

        HireVerdict(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record CompetencyComparison(
            String name,
            int beforeCorrect,
            int beforeTotal,
            int afterCorrect,
            int afterTotal) {
    }

    public record Comparison(int previousScorePercent, List<CompetencyComparison> competencies) {
    }

    public record DifficultyBreakdown(String label, int correct, int total) {
    }

    public record ProfileHistory(long previousCount, String lastType, String lastDifficulty,
                                 int lastScorePercent) {
    }

    public record DebriefFacts(
            String profileName,
            String difficulty,
            String mode,
            boolean placement,
            String estimatedLevel,
            String nextPlacementLevel,
            int scorePercent,
            int correctAnswers,
            int answeredQuestions,
            int totalQuestions,
            int timedOutQuestions,
            int unansweredQuestions,
            long averageSecondsPerQuestion,
            List<SimulationResultDTO.CompetencyResult> categories,
            List<SimulationResultDTO.CompetencyResult> skills,
            List<SimulationResultDTO.CompetencyResult> weakCategories,
            List<SimulationResultDTO.CompetencyResult> weakSkills,
            Comparison comparison,
            List<DifficultyBreakdown> difficultyBreakdown,
            ProfileHistory profileHistory,
            List<Observation> observations) {
    }

    public HireVerdict hireVerdict(DebriefFacts facts) {
        int score = facts.scorePercent();
        if (score < NOT_YET_MIN_SCORE) {
            return HireVerdict.NO_HIRE;
        }
        if (score < HIRE_WITH_RESERVE_MIN_SCORE) {
            return HireVerdict.NOT_YET;
        }
        if (score < HIRE_MIN_SCORE) {
            return HireVerdict.HIRE_WITH_RESERVE;
        }
        return levelMeetsSimulation(facts) ? HireVerdict.HIRE : HireVerdict.HIRE_WITH_RESERVE;
    }

    public String write(DebriefFacts facts) {
        HireVerdict hire = hireVerdict(facts);
        Verdict verdict = verdictFor(facts.scorePercent());
        SimulationResultDTO.CompetencyResult weakest = weakest(facts);
        String middle = previousAttemptSentence(facts);
        if (middle.isEmpty()) {
            middle = levelExplanation(facts);
        }
        StringBuilder text = new StringBuilder(verdictAndScoreSentence(hire, facts, !middle.isEmpty()));
        text.append(middle);
        String observation = observationSentence(facts);
        text.append(observation == null ? weakPointSentence(facts, weakest) : observation);
        text.append(actionSentence(facts, weakest, verdict));
        return text.toString();
    }

    private boolean levelMeetsSimulation(DebriefFacts facts) {
        String estimated = facts.estimatedLevel();
        if (estimated == null || estimated.isBlank()) {
            return true;
        }
        return estimatedLevelRank(estimated) >= requiredLevelRank(facts);
    }

    private int requiredLevelRank(DebriefFacts facts) {
        if (facts.placement()) {
            return JUNIOR_INTERMEDIATE_RANK;
        }
        String difficulty = facts.difficulty();
        if (difficulty == null || difficulty.isBlank()) {
            return BEGINNER_RANK;
        }
        if (ADVANCED_DIFFICULTY.equals(difficulty)) {
            return SENIOR_RANK;
        }
        if (INTERMEDIATE_LEVEL.equals(difficulty)) {
            return INTERMEDIATE_RANK;
        }
        return JUNIOR_RANK;
    }

    private int estimatedLevelRank(String level) {
        return switch (level) {
            case BEGINNER_LEVEL -> BEGINNER_RANK;
            case JUNIOR_LEVEL -> JUNIOR_RANK;
            case JUNIOR_INTERMEDIATE_LEVEL -> JUNIOR_INTERMEDIATE_RANK;
            case INTERMEDIATE_LEVEL -> INTERMEDIATE_RANK;
            case SENIOR_LEVEL -> SENIOR_RANK;
            case ADVANCED_CONFIRM_LEVEL -> ADVANCED_CONFIRM_RANK;
            default -> UNKNOWN_LEVEL_RANK;
        };
    }

    private String verdictAndScoreSentence(HireVerdict hire, DebriefFacts facts, boolean mergeScore) {
        String verdict = hireVerdictSentence(hire);
        if (!mergeScore) {
            return verdict + " " + scoreSentence(facts);
        }
        return verdict.substring(0, verdict.length() - 1) + " : " + scoreSentence(facts);
    }

    private String scoreSentence(DebriefFacts facts) {
        return facts.scorePercent() + " % en " + profileLabel(facts)
                + " (" + facts.correctAnswers() + "/" + facts.totalQuestions() + ").";
    }

    private String hireVerdictSentence(HireVerdict hire) {
        return switch (hire) {
            case HIRE -> HIRE_SENTENCE;
            case HIRE_WITH_RESERVE -> HIRE_WITH_RESERVE_SENTENCE;
            case NOT_YET -> NOT_YET_SENTENCE;
            case NO_HIRE -> NO_HIRE_SENTENCE;
        };
    }

    private String observationSentence(DebriefFacts facts) {
        List<Observation> observations = facts.observations();
        if (observations == null || observations.isEmpty()) {
            return null;
        }
        return " " + fixedSentence(observations.get(0).type());
    }

    private String fixedSentence(SignalType type) {
        return switch (type) {
            case INATTENTION -> "Tes erreurs viennent surtout de questions plus faciles que celles que tu as réussies : "
                    + "relis chaque option avant de valider.";
            case PRECIPITATION -> "Tu réponds trop vite sur les questions que tu rates : "
                    + "prends le temps de relire chaque option avant de valider.";
            case CHRONO -> "Tu laisses passer le chrono sur plusieurs questions : "
                    + "tranche plus vite quand tu hésites.";
            case REGULARITY_DROP -> "Tu perds en précision sur la fin du test : "
                    + "garde ton rythme jusqu'à la dernière question.";
            case REGULARITY_RISE -> "Tu montes en puissance au fil du test : "
                    + "garde cette concentration dès le début.";
            case HARD_EASE -> "Tu réussis les questions les plus difficiles avec aisance : "
                    + "c'est un vrai point fort.";
            case RELIABILITY -> "Tu ne fais aucune erreur sur les questions Junior : "
                    + "tes bases sont solides.";
            case PACE_FAST -> "Tu réponds très vite : vérifie que tu ne bâcles pas.";
            case PACE_SLOW -> "Tu prends beaucoup de temps par question : "
                    + "en entretien réel, il faudra trancher plus vite.";
        };
    }

    private Verdict verdictFor(int score) {
        if (score < NOT_YET_MIN_SCORE) {
            return Verdict.FRAGILE;
        }
        if (score < HIRE_WITH_RESERVE_MIN_SCORE) {
            return Verdict.ENCOURAGING;
        }
        if (score < HIRE_MIN_SCORE) {
            return Verdict.SOLID;
        }
        return Verdict.READY;
    }

    private String previousAttemptSentence(DebriefFacts facts) {
        if (facts.comparison() != null) {
            int previousScore = facts.comparison().previousScorePercent();
            return " Par rapport à ta simulation précédente, tu "
                    + trend(previousScore, facts.scorePercent())
                    + " : " + previousScore + " % avant, " + facts.scorePercent() + " % maintenant.";
        }
        ProfileHistory history = facts.profileHistory();
        if (history == null) {
            return "";
        }
        return " Par rapport à ta simulation précédente (" + history.lastType() + ", "
                + history.lastDifficulty() + "), tu "
                + trend(history.lastScorePercent(), facts.scorePercent())
                + " : " + history.lastScorePercent() + " % avant, " + facts.scorePercent() + " % maintenant.";
    }

    private String trend(int previousScore, int currentScore) {
        if (currentScore > previousScore) {
            return "progresses";
        }
        if (currentScore < previousScore) {
            return "recules";
        }
        return "stagnes";
    }

    private String levelExplanation(DebriefFacts facts) {
        String estimated = facts.estimatedLevel();
        boolean lowLevel = JUNIOR_LEVEL.equals(estimated) || BEGINNER_LEVEL.equals(estimated);
        if (!lowLevel || facts.scorePercent() < EXPLANATION_MIN_SCORE) {
            return "";
        }
        String dominant = dominantCorrectDifficulty(facts.difficultyBreakdown());
        if (dominant == null) {
            return "";
        }
        return " Tes bonnes réponses viennent surtout des questions " + dominant
                + " : c'est pour ça que le niveau estimé reste " + estimated + ".";
    }

    private String dominantCorrectDifficulty(List<DifficultyBreakdown> breakdown) {
        if (breakdown == null || breakdown.isEmpty()) {
            return null;
        }
        DifficultyBreakdown dominant = null;
        for (DifficultyBreakdown item : breakdown) {
            if (item.correct() <= 0) {
                continue;
            }
            if (dominant == null || item.correct() > dominant.correct()) {
                dominant = item;
            }
        }
        return dominant == null ? null : dominant.label();
    }

    private String weakPointSentence(DebriefFacts facts, SimulationResultDTO.CompetencyResult weakest) {
        if (weakest == null) {
            return facts.scorePercent() >= PERFECT_SCORE
                    ? " Aucun point faible : tu as tout bon sur cette simulation."
                    : " Aucun point faible net sur cette simulation.";
        }
        return " Ton point faible, c'est " + competency(weakest)
                + " : un recruteur te ferait travailler ça.";
    }

    private String actionSentence(DebriefFacts facts, SimulationResultDTO.CompetencyResult weakest,
                                  Verdict verdict) {
        if (facts.placement() && facts.nextPlacementLevel() != null
                && !facts.nextPlacementLevel().isBlank()) {
            String continuation = " Continue le test en niveau " + facts.nextPlacementLevel();
            if (weakest != null) {
                return continuation + ", en surveillant " + weakest.name() + '.';
            }
            return continuation + '.';
        }
        if (verdict == Verdict.READY) {
            return READY_RECOMMENDATION;
        }
        if (weakest != null) {
            return " Lance une simulation ciblée sur " + weakest.name() + '.';
        }
        return CONSOLIDATE_RECOMMENDATION;
    }

    private SimulationResultDTO.CompetencyResult weakest(DebriefFacts facts) {
        List<SimulationResultDTO.CompetencyResult> weak = firstNonEmpty(facts.weakCategories(), facts.weakSkills());
        return weak.isEmpty() ? null : weak.get(0);
    }

    private List<SimulationResultDTO.CompetencyResult> firstNonEmpty(
            List<SimulationResultDTO.CompetencyResult> first,
            List<SimulationResultDTO.CompetencyResult> second) {
        if (first != null && !first.isEmpty()) {
            return first;
        }
        if (second != null && !second.isEmpty()) {
            return second;
        }
        return List.of();
    }

    private String profileLabel(DebriefFacts facts) {
        String profile = facts.profileName() == null || facts.profileName().isBlank()
                ? "entretien technique"
                : facts.profileName();
        if (facts.difficulty() == null || facts.difficulty().isBlank()) {
            return profile;
        }
        return profile + " " + facts.difficulty();
    }

    private String competency(SimulationResultDTO.CompetencyResult result) {
        return result.name() + " (" + result.correct() + "/" + result.total() + ")";
    }
}
